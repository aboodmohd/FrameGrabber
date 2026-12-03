//! Maps requested timestamps onto the frames a decoder actually produced.

/// A requested timestamp and the video frame chosen to represent it.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Selection {
    /// Position of the request within the sampling plan.
    pub target_index: usize,
    /// The requested timestamp, in microseconds.
    pub target_us: u64,
    /// Index into the source sample list of the frame that was chosen.
    pub sample_index: usize,
    /// Presentation timestamp of the chosen frame, in microseconds.
    pub sample_us: u64,
}

/// Chooses, for every requested timestamp, the closest frame available.
///
/// `sample_pts` holds the presentation timestamp of every frame in the video, in any order.
/// The result has one entry per target, in target order. A target with no nearby frame still
/// receives the closest one that exists, so the caller always has an image to write.
pub fn select_frames(sample_pts: &[u64], targets: &[u64]) -> Vec<Selection> {
    if sample_pts.is_empty() || targets.is_empty() {
        return Vec::new();
    }

    let mut order: Vec<usize> = (0..sample_pts.len()).collect();
    order.sort_by_key(|&index| sample_pts[index]);
    let sorted: Vec<u64> = order.iter().map(|&index| sample_pts[index]).collect();

    targets
        .iter()
        .enumerate()
        .map(|(target_index, &target_us)| {
            let position = sorted.partition_point(|&sample| sample < target_us);
            let (sorted_index, sample_us) = match (position.checked_sub(1), sorted.get(position)) {
                (Some(before), Some(after)) => {
                    if target_us - sorted[before] <= *after - target_us {
                        (before, sorted[before])
                    } else {
                        (position, *after)
                    }
                }
                (Some(before), None) => (before, sorted[before]),
                (None, Some(after)) => (position, *after),
                (None, None) => unreachable!("position is inside a non-empty slice"),
            };

            Selection {
                target_index,
                target_us,
                sample_index: order[sorted_index],
                sample_us,
            }
        })
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    const SECOND: u64 = 1_000_000;

    #[test]
    fn picks_the_exact_frame_when_one_matches() {
        let samples = [0, SECOND, 2 * SECOND];
        let targets = [0, SECOND, 2 * SECOND];

        let selections = select_frames(&samples, &targets);

        assert_eq!(selections.len(), 3);
        assert_eq!(selections[1].sample_us, SECOND);
        assert_eq!(selections[1].sample_index, 1);
        assert_eq!(selections[1].target_index, 1);
    }

    #[test]
    fn picks_the_nearest_frame_when_none_matches_exactly() {
        let samples = [0, SECOND, 2 * SECOND];
        let targets = [1_100_000];

        let selections = select_frames(&samples, &targets);

        assert_eq!(selections[0].sample_us, SECOND);
        assert_eq!(selections[0].sample_index, 1);
    }

    #[test]
    fn breaks_a_tie_towards_the_earlier_frame() {
        let samples = [0, SECOND];
        let targets = [500_000];

        let selections = select_frames(&samples, &targets);

        assert_eq!(selections[0].sample_us, 0);
    }

    #[test]
    fn a_target_past_the_last_frame_uses_the_last_frame() {
        let samples = [0, SECOND];
        let targets = [10 * SECOND];

        let selections = select_frames(&samples, &targets);

        assert_eq!(selections[0].sample_us, SECOND);
        assert_eq!(selections[0].sample_index, 1);
    }

    #[test]
    fn returns_indices_into_the_original_sample_order() {
        let samples = [2 * SECOND, 0, SECOND];
        let targets = [900_000];

        let selections = select_frames(&samples, &targets);

        assert_eq!(selections[0].sample_us, SECOND);
        assert_eq!(selections[0].sample_index, 2);
    }

    #[test]
    fn returns_one_selection_per_target() {
        let samples = [0, SECOND, 2 * SECOND, 3 * SECOND];
        let targets = [0, 200_000, 400_000];

        let selections = select_frames(&samples, &targets);

        assert_eq!(selections.len(), targets.len());
        assert_eq!(
            selections.iter().map(|s| s.target_index).collect::<Vec<_>>(),
            vec![0, 1, 2]
        );
    }

    #[test]
    fn handles_a_video_with_no_frames() {
        assert!(select_frames(&[], &[0, SECOND]).is_empty());
    }

    #[test]
    fn handles_a_plan_with_no_targets() {
        assert!(select_frames(&[0, SECOND], &[]).is_empty());
    }

    #[test]
    fn handles_a_single_frame_video() {
        let selections = select_frames(&[42], &[0, 100]);

        assert_eq!(selections.len(), 2);
        assert!(selections.iter().all(|selection| selection.sample_us == 42));
    }
}
