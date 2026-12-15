//! Bounded notifications shared by the bundle and optional separate video worker.
//! Neither receiver waits for a JVM callback or for space in the queue.
use opennow_streamer_transport::{NvstReceiveEvent as Event, NvstRecovery, nvst::NvstEventSink};
use std::{
    collections::VecDeque,
    sync::{Arc, Mutex},
};

const CAPACITY: usize = 128;
const OVERFLOW: &str = "NVST control event budget exceeded; cloud session retained";
const CLOSED: &str = "NVST media receiver closed";
const TIMEOUT: &str = "NVST media timed out; cloud session retained";

#[derive(Default)]
struct State {
    authenticated: bool,
    failure: Option<&'static str>,
    pending: VecDeque<Event>,
}

#[derive(Clone, Default)]
pub(crate) struct AttachmentEvents(Arc<Mutex<State>>);

fn replaceable(event: &Event) -> bool {
    matches!(event, Event::ServerInput(_) | Event::RoundTripTime { .. })
}

// Each indispensable worker owns exactly one sink. A sibling worker may
// still hold the media channel open when control, audio or video has died.
pub(crate) struct WorkerSink(AttachmentEvents);

impl NvstEventSink for WorkerSink {
    fn publish(&self, event: Event) {
        self.0.publish(event);
    }
}

impl Drop for WorkerSink {
    fn drop(&mut self) {
        self.0.fail(CLOSED);
    }
}

impl AttachmentEvents {
    pub(crate) fn worker_sink(&self) -> WorkerSink {
        WorkerSink(self.clone())
    }

    fn fail(&self, message: &'static str) {
        self.0
            .lock()
            .unwrap_or_else(std::sync::PoisonError::into_inner)
            .failure
            .get_or_insert(message);
    }

    fn publish(&self, event: Event) {
        // Frames already use their own bounded queue. A gap arms the shared
        // keyframe flag in invalidate_picture(). Replaying an old gap through
        // JNI after the next keyframe would incorrectly rearm recovery.
        match event {
            Event::Dropped(_)
            | Event::Lifecycle(_)
            | Event::Frame(_)
            | Event::RecoveryNeeded(NvstRecovery::PacketGap { .. }) => return,
            Event::TransportReady(stage) => {
                if stage == "dtls" {
                    self.0.lock().unwrap().authenticated = true;
                }
                return;
            }
            Event::RecoveryNeeded(NvstRecovery::Timeout { .. }) => {
                self.fail(TIMEOUT);
                return;
            }
            Event::ServerInput(_)
            | Event::RoundTripTime { .. }
            | Event::InputReady(_)
            | Event::InputUnavailable(_) => {}
        }
        let mut state = self.0.lock().unwrap();
        if state.failure.is_some() {
            return;
        }
        if state.pending.len() == CAPACITY {
            // ServerInput is inbound, time-sensitive haptic feedback only. A
            // burst may supersede stale feedback, never input state transitions.
            if let Some(index) = state.pending.iter().position(replaceable) {
                state.pending.remove(index);
            } else {
                if !replaceable(&event) {
                    state.failure = Some(OVERFLOW);
                }
                return;
            }
        }
        state.pending.push_back(event);
    }

    // A non-Alliance session can complete PLAY before DTLS authentication.
    pub(crate) fn check_workers(&self) -> Result<(), &'static str> {
        self.authenticated().map(|_| ())
    }

    pub(crate) fn authenticated(&self) -> Result<bool, &'static str> {
        let state = self.0.lock().unwrap();
        state.failure.map_or(Ok(state.authenticated), Err)
    }

    pub(crate) fn take_batch(&self, batch: &mut VecDeque<Event>) -> Result<(), &'static str> {
        debug_assert!(batch.is_empty());
        let mut state = self.0.lock().unwrap();
        if let Some(error) = state.failure {
            return Err(error);
        }
        // Swap in O(1). All delivery (including JNI) happens outside the lock.
        std::mem::swap(batch, &mut state.pending);
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use opennow_streamer_transport::{NvstDropReason, NvstReceiverState};
    use std::time::Duration;

    #[test]
    fn discarded_datagrams_and_packet_gaps_never_queue_behind_the_decoder() {
        let events = AttachmentEvents::default();
        let video = events.clone();
        for i in 0..100_000 {
            video.publish(Event::Dropped(NvstDropReason::MediaConsumerBackpressured));
            video.publish(Event::RecoveryNeeded(NvstRecovery::PacketGap {
                first_missing_index: i,
                last_missing_index: i + 1,
            }));
        }
        video.publish(Event::Lifecycle(NvstReceiverState::Stopped));
        let mut batch = VecDeque::new();
        events.take_batch(&mut batch).unwrap();
        assert!(batch.is_empty());
        assert!(!events.authenticated().unwrap());
    }

    #[test]
    fn authentication_preserves_startup_events_and_only_dtls_allows_play() {
        let events = AttachmentEvents::default();
        events.publish(Event::TransportReady("sctp"));
        events.publish(Event::InputReady(2));
        assert!(!events.authenticated().unwrap());
        events.publish(Event::TransportReady("dtls"));
        assert!(events.authenticated().unwrap());
        let mut batch = VecDeque::new();
        events.take_batch(&mut batch).unwrap();
        assert_eq!(batch.pop_front(), Some(Event::InputReady(2)));
        events.take_batch(&mut batch).unwrap();
        assert!(batch.is_empty());
    }

    #[test]
    fn feedback_burst_keeps_recent_haptics_and_channel_order_in_one_bounded_batch() {
        let events = AttachmentEvents::default();
        events.publish(Event::InputReady(1));
        for i in 0..512u16 {
            events.publish(Event::ServerInput(i.to_le_bytes().to_vec()));
        }
        events.publish(Event::InputUnavailable("closed".to_owned()));
        events.publish(Event::InputReady(2));
        let mut batch = VecDeque::new();
        events.take_batch(&mut batch).unwrap();
        assert_eq!(batch.len(), CAPACITY);
        // Publishing while the first batch is still being delivered must work.
        events.publish(Event::ServerInput(vec![1]));
        assert_eq!(batch.pop_front(), Some(Event::InputReady(1)));
        for i in 512 - (CAPACITY - 3) as u16..512 {
            assert_eq!(
                batch.pop_front(),
                Some(Event::ServerInput(i.to_le_bytes().to_vec()))
            );
        }
        assert_eq!(
            batch.pop_front(),
            Some(Event::InputUnavailable("closed".to_owned()))
        );
        assert_eq!(batch.pop_front(), Some(Event::InputReady(2)));
        events.take_batch(&mut batch).unwrap();
        assert_eq!(batch.pop_front(), Some(Event::ServerInput(vec![1])));
    }

    #[test]
    fn two_workers_can_publish_during_a_stalled_callback_without_blocking_on_delivery() {
        let events = AttachmentEvents::default();
        events.publish(Event::InputReady(1));
        let mut batch = VecDeque::new();
        events.take_batch(&mut batch).unwrap();
        std::thread::scope(|scope| {
            let bundle = events.clone();
            scope.spawn(move || {
                for version in 2..=65 {
                    bundle.publish(Event::InputReady(version));
                    bundle.publish(Event::RoundTripTime {
                        rtt: Some(Duration::from_millis(3)),
                        duplicate_responses: 0,
                        input_queue_peak_us: None,
                    });
                }
            });
            let video = events.clone();
            scope.spawn(move || {
                for _ in 0..10_000 {
                    video.publish(Event::Dropped(NvstDropReason::MediaConsumerBackpressured));
                }
                video.publish(Event::TransportReady("dtls"));
            });
        });
        assert!(events.authenticated().unwrap());
        assert_eq!(batch.pop_front(), Some(Event::InputReady(1)));
        events.take_batch(&mut batch).unwrap();
        assert_eq!(batch.len(), CAPACITY);
        for version in 2..=65 {
            assert_eq!(batch.pop_front(), Some(Event::InputReady(version)));
            assert!(matches!(
                batch.pop_front(),
                Some(Event::RoundTripTime { .. })
            ));
        }
    }

    #[test]
    fn an_exited_worker_is_detected_while_the_other_media_sender_is_alive() {
        let events = AttachmentEvents::default();
        let bundle = events.worker_sink();
        let video = events.worker_sink();
        bundle.publish(Event::TransportReady("dtls"));
        assert!(events.authenticated().unwrap());
        drop(video);
        bundle.publish(Event::InputReady(1));
        assert_eq!(events.check_workers(), Err(CLOSED));
        assert_eq!(events.take_batch(&mut VecDeque::new()), Err(CLOSED));
        assert_eq!(events.authenticated(), Err(CLOSED));
    }

    #[test]
    fn worker_shutdown_does_not_replace_the_reason_needed_for_resume() {
        let events = AttachmentEvents::default();
        let bundle = events.worker_sink();
        bundle.publish(Event::RecoveryNeeded(NvstRecovery::Timeout {
            idle_for: Duration::from_secs(8),
        }));
        drop(bundle);
        assert_eq!(events.authenticated(), Err(TIMEOUT));
        assert_eq!(events.take_batch(&mut VecDeque::new()), Err(TIMEOUT));
    }

    #[test]
    fn critical_overflow_and_timeout_are_visible_even_at_capacity() {
        for timeout in [false, true] {
            let events = AttachmentEvents::default();
            for i in 0..CAPACITY {
                events.publish(Event::InputReady(i as u16));
            }
            events.publish(Event::ServerInput(vec![1]));
            assert_eq!(events.authenticated(), Ok(false));
            let error = if timeout {
                events.publish(Event::RecoveryNeeded(NvstRecovery::Timeout {
                    idle_for: Duration::from_secs(8),
                }));
                TIMEOUT
            } else {
                events.publish(Event::InputUnavailable("closed".to_owned()));
                OVERFLOW
            };
            events.publish(Event::TransportReady("dtls"));
            assert_eq!(events.authenticated(), Err(error));
            assert_eq!(events.take_batch(&mut VecDeque::new()), Err(error));
        }
    }
}
