use std::sync::Arc;
use std::sync::Once;
use std::sync::mpsc::{SyncSender, TrySendError};

use str0m::crypto::from_feature_flags;
use thiserror::Error;

pub mod nvst;
mod nvst_control;
mod nvst_input;

pub use nvst::{
    BoundedFrameQueue, EncodedVideoAccessUnit, NvstBundleIdentity, NvstConfigError, NvstDropReason,
    NvstReceiveEvent, NvstReceiverState, NvstRecovery, NvstSrtpProfile, NvstUdpReceiverControl,
    NvstUdpReceiverError, NvstUdpReceiverSession, NvstUnsupportedFeature, NvstVideoCodec,
    NvstVideoConfig, NvstVideoReceiver, ReservedNvstBundle, SharedNvstFeedback,
    advertised_nvst_ipv4, parse_nvst_video_handoff, reserve_nvst_mjolnir_udp_socket,
    reserve_nvst_udp_socket, spawn_nvst_mjolnir_receiver, spawn_nvst_udp_receiver,
    spawn_nvst_udp_receiver_with_socket,
};

static INSTALL_CRYPTO: Once = Once::new();

#[derive(Debug, Error)]
pub enum TransportError {
    #[error("input channel is not ready")]
    InputNotReady,
    #[error("input queue is full")]
    InputBackpressured,
    #[error("encoded media consumer is no longer running")]
    MediaConsumerClosed,
    #[error("encoded media consumer is backpressured")]
    MediaConsumerBackpressured,
    #[error("transport worker is no longer running")]
    Closed,
}

impl TransportError {
    pub const fn code(&self) -> &'static str {
        match self {
            Self::InputNotReady => "input-not-ready",
            Self::InputBackpressured => "input-backpressured",
            Self::MediaConsumerClosed => "media-consumer-closed",
            Self::MediaConsumerBackpressured => "media-consumer-backpressured",
            Self::Closed => "transport-closed",
        }
    }
}

/// Video has one decoder and can move directly from the assembler. Opus
/// packets can already be shared by the transport, so keep that storage.
#[derive(Debug, Clone)]
pub enum MediaPayload {
    Video(Vec<u8>),
    Audio(Arc<[u8]>),
}

impl MediaPayload {
    fn video(mut bytes: Vec<u8>) -> Self {
        // Bound spare capacity carried into the eight-slot consumer queue.
        // Small frames keep their original allocation, even after AUD trimming.
        if bytes.capacity() - bytes.len() > 32 * 1024 {
            bytes.shrink_to_fit();
        }
        Self::Video(bytes)
    }
}

impl std::ops::Deref for MediaPayload {
    type Target = [u8];

    fn deref(&self) -> &[u8] {
        match self {
            Self::Video(bytes) => bytes,
            Self::Audio(bytes) => bytes,
        }
    }
}

#[derive(Debug, Clone)]
pub struct EncodedMediaFrame {
    pub mid: String,
    pub codec: &'static str,
    pub payload: MediaPayload,
    /// Sender-authored video frame index from the NVST GS packet header.
    /// Audio and transports without an equivalent identifier leave this unset.
    pub frame_index: Option<u32>,
    pub rtp_timestamp: u64,
    pub clock_rate_hz: u32,
    pub channels: Option<u8>,
    pub received_at_us: u64,
    pub keyframe: bool,
    pub contiguous: bool,
}

pub type MediaConsumer = SyncSender<EncodedMediaFrame>;

/// Independent bounded sinks prevent a stalled video decoder from starving audio.
pub struct NvstMediaConsumers {
    pub video: MediaConsumer,
    pub audio: MediaConsumer,
}

impl From<MediaConsumer> for NvstMediaConsumers {
    fn from(video: MediaConsumer) -> Self {
        Self { audio: video.clone(), video }
    }
}

pub fn install_crypto() {
    INSTALL_CRYPTO.call_once(|| from_feature_flags().install_process_default());
}

fn deliver_media_frame(
    consumer: &MediaConsumer,
    frame: EncodedMediaFrame,
) -> Result<(), TransportError> {
    consumer.try_send(frame).map_err(|error| match error {
        TrySendError::Full(_) => TransportError::MediaConsumerBackpressured,
        TrySendError::Disconnected(_) => TransportError::MediaConsumerClosed,
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    fn frame() -> EncodedMediaFrame {
        EncodedMediaFrame {
            mid: "video-0".to_owned(),
            codec: "H264",
            payload: MediaPayload::video(vec![1, 2, 3, 4]),
            frame_index: Some(42),
            rtp_timestamp: 180_000,
            clock_rate_hz: 90_000,
            channels: None,
            received_at_us: 2_500,
            keyframe: true,
            contiguous: true,
        }
    }

    #[test]
    fn media_delivery_preserves_shared_payload() {
        let (consumer, receiver) = std::sync::mpsc::sync_channel(1);
        let payload: Arc<[u8]> = Arc::from([1, 2, 3, 4]);
        let expected = EncodedMediaFrame {
            codec: "opus",
            payload: MediaPayload::Audio(payload.clone()),
            ..frame()
        };
        deliver_media_frame(&consumer, expected).expect("frame delivery");
        let delivered = receiver.recv().expect("delivered frame");
        let MediaPayload::Audio(received) = delivered.payload else {
            panic!("audio payload changed storage");
        };
        assert!(Arc::ptr_eq(&received, &payload));
    }

    #[test]
    fn video_moves_to_decoder_without_copying_or_exposing_padding() {
        let (consumer, receiver) = std::sync::mpsc::sync_channel(1);
        let mut bytes = vec![0x77; 64 * 1024];
        bytes.truncate(52 * 1024);
        let ptr = bytes.as_ptr();
        deliver_media_frame(&consumer, EncodedMediaFrame {
            payload: MediaPayload::video(bytes),
            ..frame()
        }).unwrap();
        let delivered = receiver.recv().unwrap();
        assert_eq!(delivered.payload.as_ptr(), ptr);
        assert_eq!(delivered.payload.len(), 52 * 1024);
        assert!(delivered.payload.iter().all(|byte| *byte == 0x77));
    }

    #[test]
    fn video_does_not_retain_large_slack_after_truncation() {
        let mut bytes = vec![0x31; 1024 * 1024];
        bytes.truncate(2048);
        let MediaPayload::Video(data) = MediaPayload::video(bytes) else {
            panic!("expected owned video");
        };
        assert_eq!(data.len(), 2048);
        assert!(data.capacity() <= 2048 + 32 * 1024);
    }

    #[test]
    fn media_delivery_reports_bounded_queue_backpressure() {
        let (consumer, _receiver) = std::sync::mpsc::sync_channel(1);
        deliver_media_frame(&consumer, frame()).expect("first frame delivery");
        assert!(matches!(
            deliver_media_frame(&consumer, frame()),
            Err(TransportError::MediaConsumerBackpressured)
        ));
    }
}
