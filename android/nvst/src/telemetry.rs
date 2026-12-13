//! JNI samples consume their own counters. They never reset RTCP or sender feedback.
use std::time::Duration;

#[derive(Default)]
pub struct ReceiverWindow {
    previous_packets: Option<(u32, u32)>,
    rtt: Option<Duration>,
    duplicate_responses: u64,
    input: Option<Duration>,
    assembly: Option<Duration>,
    submission: Option<Duration>,
}

impl ReceiverWindow {
    pub fn probe(&mut self, rtt: Option<Duration>, duplicates: u64, input_us: Option<u64>) {
        self.rtt = rtt.or(self.rtt);
        self.duplicate_responses = duplicates;
        self.input = self.input.max(input_us.map(Duration::from_micros));
    }

    pub fn frame(&mut self, assembly: Duration, submission: Duration) {
        self.assembly = self.assembly.max(Some(assembly));
        self.submission = self.submission.max(Some(submission));
    }

    /// CSV, all durations in ms. A blank field is an unavailable measurement.
    /// Keep the original four columns for compatibility.
    pub fn take(&mut self, network: Option<(f64, f64)>, packets: (u32, u32)) -> String {
        let previous = self.previous_packets.replace(packets);
        let received = previous.and_then(|prior| packets.1.checked_sub(prior.1));
        let expected = previous.and_then(|prior| packets.0.checked_sub(prior.0));
        // No updated RTP observations during a pause. Never replay old jitter.
        let network = network.filter(|_| packets.1 > 0 && received != Some(0));
        // Report only intervals with packet traffic and a valid sequence
        // frontier. Late arrivals may exceed newly expected packets.
        let recent_loss = match (expected, received) {
            (Some(n), Some(got)) if n > 0 && got > 0 && got <= n => {
                Some(f64::from(n - got) * 100.0 / f64::from(n))
            }
            _ => None,
        };
        fn number(value: Option<f64>) -> String {
            value.map(|n| n.to_string()).unwrap_or_default()
        }
        fn millis(value: Option<Duration>) -> String {
            number(value.map(|d| d.as_secs_f64() * 1000.0))
        }
        format!(
            "{},{},{},{},{},{},{},{}",
            number(network.map(|it| it.0)),
            number(network.map(|it| it.1)),
            millis(self.rtt.take()),
            self.duplicate_responses,
            millis(self.input.take()),
            millis(self.assembly.take()),
            millis(self.submission.take()),
            number(recent_loss),
        )
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn independent_maxima_and_probes_are_emitted_only_once() {
        let mut window = ReceiverWindow::default();
        window.frame(Duration::from_millis(6), Duration::from_millis(2));
        window.frame(Duration::from_millis(5), Duration::from_millis(18));
        window.probe(Some(Duration::from_millis(24)), 1, Some(1750));
        window.probe(None, 2, Some(200));
        assert_eq!(
            window.take(Some((2.0, 1.0)), (100, 99)),
            "2,1,24,2,1.75,6,18,"
        );
        assert_eq!(window.take(Some((2.0, 1.0)), (100, 99)), ",,,2,,,,");
        window.probe(None, 2, Some(0));
        assert_eq!(window.take(Some((3.0, 2.5)), (200, 195)), "3,2.5,,2,0,,,4");
    }

    #[test]
    fn late_recovery_reset_empty_and_sequence_wrap_are_not_loss_spikes() {
        let mut window = ReceiverWindow::default();
        for packets in [(0, 0), (100, 92), (102, 100), (103, 100), (1, 1), (0, 0)] {
            let detail = window.take(None, packets);
            let columns = detail.split(',').collect::<Vec<_>>();
            assert_eq!(columns.len(), 8);
            if packets != (100, 92) {
                assert_eq!(columns[7], "");
            }
        }
    }
}
