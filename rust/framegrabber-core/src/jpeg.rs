//! JPEG encoding for the captured frames.

/// Why a frame could not be encoded.
#[derive(Debug, thiserror::Error)]
pub enum JpegError {
    #[error("the pixel buffer holds {actual} bytes but {expected} were expected")]
    BufferSizeMismatch { actual: usize, expected: usize },
    #[error("the image dimensions must not be zero")]
    EmptyImage,
    #[error("the frame could not be encoded as JPEG: {0}")]
    Encode(#[from] image::ImageError),
}

/// Encodes packed RGB pixels as a JPEG.
///
/// `quality` runs from 1 to 100; values outside that range are clamped.
pub fn encode_jpeg(rgb: &[u8], width: u32, height: u32, quality: u8) -> Result<Vec<u8>, JpegError> {
    if width == 0 || height == 0 {
        return Err(JpegError::EmptyImage);
    }

    let expected = width as usize * height as usize * 3;
    if rgb.len() != expected {
        return Err(JpegError::BufferSizeMismatch {
            actual: rgb.len(),
            expected,
        });
    }

    let quality = quality.clamp(1, 100);
    let mut encoded = Vec::new();
    let mut encoder = image::codecs::jpeg::JpegEncoder::new_with_quality(&mut encoded, quality);
    encoder.encode(
        rgb,
        width,
        height,
        image::ExtendedColorType::Rgb8,
    )?;

    Ok(encoded)
}

/// Rough size of the JPEG a frame of these dimensions would produce.
///
/// Used only to show the user how much space an extraction will need, so it trades accuracy
/// for being instant.
pub fn estimate_jpeg_bytes(width: u32, height: u32, quality: u8) -> u64 {
    let pixels = width as f64 * height as f64;
    let quality_factor = (quality.clamp(1, 100) as f64 / 90.0).max(0.05);
    let bytes = pixels * 0.25 * quality_factor;
    (bytes / 1024.0).round() as u64 * 1024
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn encodes_a_valid_jpeg_stream() {
        let rgb = vec![255u8; 4 * 4 * 3];

        let encoded = encode_jpeg(&rgb, 4, 4, 90).expect("encoded");

        assert_eq!(&encoded[0..2], &[0xFF, 0xD8]);
        assert_eq!(&encoded[encoded.len() - 2..], &[0xFF, 0xD9]);
    }

    #[test]
    fn round_trips_the_pixels() {
        let mut rgb = vec![0u8; 2 * 2 * 3];
        for pixel in rgb.as_chunks_mut::<3>().0 {
            pixel[0] = 255;
        }

        let encoded = encode_jpeg(&rgb, 2, 2, 95).expect("encoded");
        let decoded = image::load_from_memory(&encoded)
            .expect("decoded")
            .to_rgb8();
        let pixel = decoded.get_pixel(0, 0).0;

        assert!(pixel[0] > 240, "red was {}", pixel[0]);
        assert!(pixel[1] < 20, "green was {}", pixel[1]);
        assert!(pixel[2] < 20, "blue was {}", pixel[2]);
    }

    #[test]
    fn rejects_a_buffer_that_does_not_match_the_dimensions() {
        let error = encode_jpeg(&[0u8; 5], 2, 2, 90).expect_err("should fail");

        assert!(matches!(error, JpegError::BufferSizeMismatch { .. }));
    }

    #[test]
    fn rejects_empty_dimensions() {
        let error = encode_jpeg(&[], 0, 0, 90).expect_err("should fail");

        assert!(matches!(error, JpegError::EmptyImage));
    }

    #[test]
    fn clamps_an_out_of_range_quality() {
        let rgb = vec![128u8; 2 * 2 * 3];

        let lowest = encode_jpeg(&rgb, 2, 2, 0).expect("encoded");
        let lowest_allowed = encode_jpeg(&rgb, 2, 2, 1).expect("encoded");
        let highest = encode_jpeg(&rgb, 2, 2, 200).expect("encoded");
        let highest_allowed = encode_jpeg(&rgb, 2, 2, 100).expect("encoded");

        assert_eq!(lowest.len(), lowest_allowed.len());
        assert_eq!(highest.len(), highest_allowed.len());
    }

    #[test]
    fn estimates_a_plausible_size_for_a_full_hd_frame() {
        let estimate = estimate_jpeg_bytes(1920, 1080, 90);

        assert!(
            (400_000..=700_000).contains(&estimate),
            "estimate was {estimate}"
        );
    }

    #[test]
    fn a_higher_quality_estimate_is_larger() {
        assert!(estimate_jpeg_bytes(1920, 1080, 95) > estimate_jpeg_bytes(1920, 1080, 50));
    }
}
