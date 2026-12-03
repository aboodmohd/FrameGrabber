//! Turns a decoded frame the way the video says it should be seen.
//!
//! Phone cameras store portrait video as landscape frames plus a rotation hint. The decoder
//! hands back the stored pixels, so the photo has to be turned afterwards.

/// How far a frame has to be turned before it is the right way up.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Rotation {
    /// The frame is already the right way up.
    None,
    /// The frame has to be turned a quarter turn clockwise.
    Clockwise90,
    /// The frame has to be turned upside down.
    UpsideDown,
    /// The frame has to be turned a quarter turn anticlockwise.
    CounterClockwise90,
}

impl Rotation {
    /// Reads the rotation hint of a video, normalising it to one of the four upright angles.
    pub fn from_degrees(degrees: i32) -> Self {
        match ((degrees % 360) + 360) % 360 {
            90 => Rotation::Clockwise90,
            180 => Rotation::UpsideDown,
            270 => Rotation::CounterClockwise90,
            _ => Rotation::None,
        }
    }

    /// Whether the frame needs no turning at all.
    pub fn is_identity(self) -> bool {
        self == Rotation::None
    }

    /// Whether turning the frame swaps its width and its height.
    pub fn swaps_axes(self) -> bool {
        matches!(self, Rotation::Clockwise90 | Rotation::CounterClockwise90)
    }
}

/// Turns packed RGB pixels.
///
/// Returns the turned pixels together with their new dimensions.
pub fn rotate_rgb(rgb: &[u8], width: u32, height: u32, rotation: Rotation) -> (Vec<u8>, u32, u32) {
    let (width, height) = (width as usize, height as usize);
    let expected = width * height * 3;
    if rgb.len() != expected {
        return (rgb.to_vec(), width as u32, height as u32);
    }

    match rotation {
        Rotation::None => (rgb.to_vec(), width as u32, height as u32),
        Rotation::Clockwise90 => {
            let mut turned = vec![0u8; expected];
            for y in 0..height {
                for x in 0..width {
                    let source = (y * width + x) * 3;
                    let target = (x * height + (height - 1 - y)) * 3;
                    turned[target..target + 3].copy_from_slice(&rgb[source..source + 3]);
                }
            }
            (turned, height as u32, width as u32)
        }
        Rotation::UpsideDown => {
            let mut turned = vec![0u8; expected];
            for y in 0..height {
                for x in 0..width {
                    let source = (y * width + x) * 3;
                    let target = ((height - 1 - y) * width + (width - 1 - x)) * 3;
                    turned[target..target + 3].copy_from_slice(&rgb[source..source + 3]);
                }
            }
            (turned, width as u32, height as u32)
        }
        Rotation::CounterClockwise90 => {
            let mut turned = vec![0u8; expected];
            for y in 0..height {
                for x in 0..width {
                    let source = (y * width + x) * 3;
                    let target = ((width - 1 - x) * height + y) * 3;
                    turned[target..target + 3].copy_from_slice(&rgb[source..source + 3]);
                }
            }
            (turned, height as u32, width as u32)
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const RED: [u8; 3] = [255, 0, 0];
    const BLUE: [u8; 3] = [0, 0, 255];

    fn two_pixels() -> Vec<u8> {
        let mut pixels = Vec::new();
        pixels.extend_from_slice(&RED);
        pixels.extend_from_slice(&BLUE);
        pixels
    }

    fn pixel(pixels: &[u8], index: usize) -> [u8; 3] {
        let mut triple = [0u8; 3];
        triple.copy_from_slice(&pixels[index * 3..index * 3 + 3]);
        triple
    }

    #[test]
    fn reads_the_four_upright_angles() {
        assert_eq!(Rotation::from_degrees(0), Rotation::None);
        assert_eq!(Rotation::from_degrees(90), Rotation::Clockwise90);
        assert_eq!(Rotation::from_degrees(180), Rotation::UpsideDown);
        assert_eq!(Rotation::from_degrees(270), Rotation::CounterClockwise90);
    }

    #[test]
    fn normalises_angles_outside_one_turn() {
        assert_eq!(Rotation::from_degrees(450), Rotation::Clockwise90);
        assert_eq!(Rotation::from_degrees(-90), Rotation::CounterClockwise90);
        assert_eq!(Rotation::from_degrees(720), Rotation::None);
    }

    #[test]
    fn a_quarter_turn_swaps_the_dimensions() {
        assert!(Rotation::Clockwise90.swaps_axes());
        assert!(!Rotation::UpsideDown.swaps_axes());
        assert!(Rotation::None.is_identity());
    }

    #[test]
    fn leaves_an_upright_frame_alone() {
        let pixels = two_pixels();

        let (turned, width, height) = rotate_rgb(&pixels, 2, 1, Rotation::None);

        assert_eq!((width, height), (2, 1));
        assert_eq!(turned, pixels);
    }

    #[test]
    fn a_quarter_turn_clockwise_moves_the_left_column_to_the_top() {
        let pixels = two_pixels();

        let (turned, width, height) = rotate_rgb(&pixels, 2, 1, Rotation::Clockwise90);

        assert_eq!((width, height), (1, 2));
        assert_eq!(pixel(&turned, 0), RED);
        assert_eq!(pixel(&turned, 1), BLUE);
    }

    #[test]
    fn a_quarter_turn_anticlockwise_moves_the_right_column_to_the_top() {
        let pixels = two_pixels();

        let (turned, width, height) = rotate_rgb(&pixels, 2, 1, Rotation::CounterClockwise90);

        assert_eq!((width, height), (1, 2));
        assert_eq!(pixel(&turned, 0), BLUE);
        assert_eq!(pixel(&turned, 1), RED);
    }

    #[test]
    fn a_half_turn_reverses_both_axes() {
        let pixels = two_pixels();

        let (turned, width, height) = rotate_rgb(&pixels, 2, 1, Rotation::UpsideDown);

        assert_eq!((width, height), (2, 1));
        assert_eq!(pixel(&turned, 0), BLUE);
        assert_eq!(pixel(&turned, 1), RED);
    }

    #[test]
    fn four_quarter_turns_give_the_frame_back() {
        let pixels = two_pixels();

        let (turned, width, height) = rotate_rgb(&pixels, 2, 1, Rotation::Clockwise90);
        let (turned, width, height) = rotate_rgb(&turned, width, height, Rotation::Clockwise90);
        let (turned, width, height) = rotate_rgb(&turned, width, height, Rotation::Clockwise90);
        let (turned, width, height) = rotate_rgb(&turned, width, height, Rotation::Clockwise90);

        assert_eq!((width, height), (2, 1));
        assert_eq!(turned, pixels);
    }
}
