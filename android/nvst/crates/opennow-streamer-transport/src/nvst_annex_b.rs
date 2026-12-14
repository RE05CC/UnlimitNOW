//! The access unit has already been assembled. Classify keyframes and find
//! a terminal access-unit delimiter together instead of walking the frame twice.
use super::NvstVideoCodec;

pub(super) fn finish(codec: NvstVideoCodec, bytes: &mut Vec<u8>, av1_hint: bool) -> bool {
    if codec == NvstVideoCodec::Av1 {
        return av1_hint;
    }
    let mut keyframe = false;
    let mut trailing_delimiter = None;
    // Both Annex B prefixes end in 00 00 01. Include exactly one extra zero
    // when truncating a four-byte prefix, leaving earlier padding untouched.
    for start in memchr::memmem::find_iter(bytes, b"\0\0\x01") {
        trailing_delimiter = None;
        let Some(header) = bytes.get(start + 3) else {
            break;
        };
        let delimiter = match codec {
            NvstVideoCodec::H264 => {
                let kind = header & 0x1f;
                keyframe |= kind == 5;
                kind == 9
            }
            NvstVideoCodec::H265 => {
                let kind = (header >> 1) & 0x3f;
                keyframe |= matches!(kind, 16..=21);
                kind == 35
            }
            NvstVideoCodec::Av1 => unreachable!(),
        };
        if delimiter {
            let extra_zero = start > 0 && bytes[start - 1] == 0;
            trailing_delimiter = Some(start - usize::from(extra_zero));
        }
    }
    if let Some(end) = trailing_delimiter {
        bytes.truncate(end);
    }
    keyframe
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::hint::black_box;
    use std::time::Instant;

    // Scalar two-pass reference from the handoff, independent of the new scanner.
    fn reference(codec: NvstVideoCodec, bytes: &mut Vec<u8>, hint: bool) -> bool {
        if codec == NvstVideoCodec::Av1 {
            return hint;
        }
        let mut offset = 0;
        let mut last = None;
        while let Some((start, len)) = super::super::find_annex_b_start_code(&bytes[offset..]) {
            let start = offset + start;
            offset = start + len;
            last = Some((start, offset));
        }
        if let Some((start, offset)) = last
            && bytes.get(offset).is_some_and(|h| match codec {
                NvstVideoCodec::H264 => h & 31 == 9,
                NvstVideoCodec::H265 => (h >> 1) & 63 == 35,
                _ => false,
            })
        {
            bytes.truncate(start);
        }
        let mut offset = 0;
        while let Some((start, len)) = super::super::find_annex_b_start_code(&bytes[offset..]) {
            offset += start + len;
            if bytes.get(offset).is_some_and(|h| match codec {
                NvstVideoCodec::H264 => h & 31 == 5,
                NvstVideoCodec::H265 => matches!((h >> 1) & 63, 16..=21),
                _ => false,
            }) {
                return true;
            }
        }
        false
    }

    #[test]
    fn matches_reference_for_mixed_prefixes_truncation_and_every_header() {
        for codec in [
            NvstVideoCodec::H264,
            NvstVideoCodec::H265,
            NvstVideoCodec::Av1,
        ] {
            for header in 0..=255 {
                for zeros in 0..=5 {
                    let mut bytes = vec![0, 0, 0, 1, header, 0, 0, 3, 1];
                    bytes.extend(std::iter::repeat_n(0, zeros));
                    bytes.extend([1, header, 0x80, 0, 0, 1]);
                    for len in [0, 3, bytes.len() - 3, bytes.len() - 2, bytes.len()] {
                        let mut old = bytes[..len].to_vec();
                        let mut new = old.clone();
                        let hint = header & 1 != 0;
                        assert_eq!(
                            finish(codec, &mut new, hint),
                            reference(codec, &mut old, hint)
                        );
                        assert_eq!(new, old, "{codec:?} {header} {zeros} {len}");
                    }
                }
            }
        }
    }

    #[test]
    #[ignore = "host CPU measurement only, use --release --nocapture"]
    fn compare_access_unit_scans() {
        for codec in [NvstVideoCodec::H264, NvstVideoCodec::H265] {
            for size in [4096, 65536, 262144] {
                // Fixed pseudo-random non-IDR picture with four slices.
                let mut state = 17u32;
                let mut bytes: Vec<u8> = (0..size)
                    .map(|_| {
                        state = state.wrapping_mul(1664525).wrapping_add(1013904223);
                        (state >> 24) as u8
                    })
                    .collect();
                for slice in bytes.chunks_mut(size / 4) {
                    slice[..5].copy_from_slice(&[0, 0, 0, 1, 0x41]);
                }
                let rounds = 4 * 1024 * 1024 / size;
                for run in 0..=8 {
                    for new in if run % 2 == 0 {
                        [false, true]
                    } else {
                        [true, false]
                    } {
                        let scan = if new { finish } else { reference };
                        let start = Instant::now();
                        for _ in 0..rounds {
                            assert!(!scan(black_box(codec), black_box(&mut bytes), false));
                        }
                        let ns = start.elapsed().as_nanos() / rounds as u128;
                        assert_eq!(bytes.len(), size);
                        if run != 0 {
                            println!("scan,{codec:?},{size},{run},{new},{ns}");
                        }
                    }
                }
            }
        }
    }
}
