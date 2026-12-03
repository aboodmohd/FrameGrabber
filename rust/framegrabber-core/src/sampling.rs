//! Sampling plan: which timestamps of a video should become photos.

/// Shortest interval the app offers, in milliseconds.
pub const MIN_INTERVAL_MS: u64 = 100;
/// Longest interval the app offers, in milliseconds.
pub const MAX_INTERVAL_MS: u64 = 60_000;
/// Upper bound on how many photos one extraction may produce.
pub const MAX_FRAMES: usize = 10_000;

/// Why a sampling request cannot be honoured.
#[derive(Debug, Clone, Copy, PartialEq, Eq, thiserror::Error)]
pub enum SamplingError {
    #[error("the video has no duration")]
    EmptyVideo,
    #[error("the interval must be at least {MIN_INTERVAL_MS} ms")]
    IntervalTooSmall,
    #[error("the interval must be at most {MAX_INTERVAL_MS} ms")]
    IntervalTooLarge,
    #[error("that interval would capture {count} photos, more than the {MAX_FRAMES} photo limit")]
    TooManyFrames { count: usize },
}

/// A validated request to sample a video at a fixed interval.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct SamplingPlan {
    duration_us: u64,
    interval_us: u64,
}

impl SamplingPlan {
    /// Builds a plan, rejecting intervals and frame counts the app refuses to attempt.
    pub fn new(duration_us: u64, interval_ms: u64) -> Result<Self, SamplingError> {
        if duration_us == 0 {
            return Err(SamplingError::EmptyVideo);
        }
        if interval_ms < MIN_INTERVAL_MS {
            return Err(SamplingError::IntervalTooSmall);
        }
        if interval_ms > MAX_INTERVAL_MS {
            return Err(SamplingError::IntervalTooLarge);
        }

        let interval_us = interval_ms.saturating_mul(1_000);
        let count = frame_count(duration_us, interval_us);
        if count > MAX_FRAMES {
            return Err(SamplingError::TooManyFrames { count });
        }

        Ok(Self {
            duration_us,
            interval_us,
        })
    }

    /// The timestamps to capture, in microseconds, starting at zero.
    pub fn targets(&self) -> Vec<u64> {
        (0..self.count())
            .map(|index| index as u64 * self.interval_us)
            .collect()
    }

    /// How many photos this plan produces.
    pub fn count(&self) -> usize {
        frame_count(self.duration_us, self.interval_us)
    }

    /// Length of the source video in microseconds.
    pub fn duration_us(&self) -> u64 {
        self.duration_us
    }

    /// Distance between captured frames in microseconds.
    pub fn interval_us(&self) -> u64 {
        self.interval_us
    }
}

/// Number of photos for a given duration and interval.
///
/// The interval grid starts at zero and the last capture always falls inside the video, so the
/// count rounds up: a 1 second video sampled every 300 ms yields captures at 0, 300, 600 and
/// 900 ms.
fn frame_count(duration_us: u64, interval_us: u64) -> usize {
    if interval_us == 0 {
        return 0;
    }
    duration_us.div_ceil(interval_us).max(1) as usize
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn one_minute_at_200ms_yields_300_photos() {
        let plan = SamplingPlan::new(60_000_000, 200).expect("plan");

        assert_eq!(plan.count(), 300);
        assert_eq!(plan.targets().len(), 300);
        assert_eq!(plan.targets().first(), Some(&0));
        assert_eq!(plan.targets().last(), Some(&59_800_000));
    }

    #[test]
    fn every_target_falls_before_the_end_of_the_video() {
        let plan = SamplingPlan::new(1_000_000, 300).expect("plan");

        assert_eq!(plan.targets(), vec![0, 300_000, 600_000, 900_000]);
    }

    #[test]
    fn a_video_shorter_than_the_interval_still_yields_one_photo() {
        let plan = SamplingPlan::new(120_000, 1_000).expect("plan");

        assert_eq!(plan.targets(), vec![0]);
    }

    #[test]
    fn accepts_the_shortest_supported_interval() {
        assert!(SamplingPlan::new(10_000_000, MIN_INTERVAL_MS).is_ok());
    }

    #[test]
    fn accepts_the_longest_supported_interval() {
        assert!(SamplingPlan::new(10_000_000, MAX_INTERVAL_MS).is_ok());
    }

    #[test]
    fn rejects_an_interval_below_the_minimum() {
        assert_eq!(
            SamplingPlan::new(10_000_000, MIN_INTERVAL_MS - 1),
            Err(SamplingError::IntervalTooSmall)
        );
    }

    #[test]
    fn rejects_an_interval_above_the_maximum() {
        assert_eq!(
            SamplingPlan::new(10_000_000, MAX_INTERVAL_MS + 1),
            Err(SamplingError::IntervalTooLarge)
        );
    }

    #[test]
    fn rejects_a_video_with_no_duration() {
        assert_eq!(SamplingPlan::new(0, 200), Err(SamplingError::EmptyVideo));
    }

    #[test]
    fn rejects_a_plan_beyond_the_photo_limit() {
        assert_eq!(
            SamplingPlan::new(3_600_000_000, 100),
            Err(SamplingError::TooManyFrames { count: 36_000 })
        );
    }

    #[test]
    fn a_video_shorter_than_a_second_at_the_minimum_interval_is_under_the_limit() {
        assert!(SamplingPlan::new(900_000, 100).is_ok());
    }
}
