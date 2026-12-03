//! Names the captured photos after their position in the sequence and their timecode.

/// Formats a timestamp as `MMmSSsMMM`, the way an edit list writes it.
pub fn timecode(pts_us: u64) -> String {
    let total_millis = pts_us / 1_000;
    let minutes = total_millis / 60_000;
    let seconds = (total_millis / 1_000) % 60;
    let millis = total_millis % 1_000;

    format!("{minutes:02}m{seconds:02}s{millis:03}")
}

/// Builds the file name for one captured frame.
///
/// The index keeps the files in capture order; the timecode says which moment of the video
/// the frame came from.
pub fn frame_file_name(index: usize, pts_us: u64) -> String {
    format!("frame_{index:05}_{}.jpg", timecode(pts_us))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn formats_the_start_of_a_video() {
        assert_eq!(timecode(0), "00m00s000");
    }

    #[test]
    fn formats_a_fractional_second() {
        assert_eq!(timecode(200_000), "00m00s200");
    }

    #[test]
    fn formats_minutes_and_seconds() {
        assert_eq!(timecode(61_500_000), "01m01s500");
    }

    #[test]
    fn formats_a_long_video() {
        assert_eq!(timecode(3_600_000_000), "60m00s000");
    }

    #[test]
    fn builds_a_file_name_with_the_index_and_timecode() {
        assert_eq!(frame_file_name(42, 200_000), "frame_00042_00m00s200.jpg");
    }

    #[test]
    fn builds_a_file_name_for_the_first_frame() {
        assert_eq!(frame_file_name(0, 0), "frame_00000_00m00s000.jpg");
    }

    #[test]
    fn keeps_the_index_in_capture_order() {
        let names: Vec<String> = (0..3).map(|index| frame_file_name(index, 0)).collect();

        assert_eq!(
            names,
            vec![
                "frame_00000_00m00s000.jpg",
                "frame_00001_00m00s000.jpg",
                "frame_00002_00m00s000.jpg",
            ]
        );
    }
}
