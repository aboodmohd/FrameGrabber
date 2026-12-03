//! Converts decoded video pixels from YUV 4:2:0 into RGB.
//!
//! Android's video decoders hand back YUV 4:2:0 planes. The luma plane has one sample per
//! pixel; the chroma planes have one sample per 2×2 block. Each plane carries its own row
//! stride and pixel stride because the decoder is free to pad rows and to interleave the
//! chroma samples, so the layout is described by the caller rather than assumed here.

/// One colour plane of a decoded frame.
#[derive(Debug, Clone, Copy)]
pub struct Plane<'a> {
    data: &'a [u8],
    row_stride: usize,
    pixel_stride: usize,
}

impl<'a> Plane<'a> {
    /// Describes a plane: the bytes, how far apart two rows are, and how far apart two
    /// samples in a row are.
    pub fn new(data: &'a [u8], row_stride: usize, pixel_stride: usize) -> Self {
        Self {
            data,
            row_stride,
            pixel_stride,
        }
    }

    /// Reads the sample at `(x, y)`. Reads past the end of the plane yield black rather than
    /// panicking, which keeps a malformed frame from taking the whole extraction down.
    pub fn byte_at(&self, x: usize, y: usize) -> u8 {
        self.byte_at_or(x, y, 0)
    }

    /// Reads the sample at `(x, y)`, substituting `fallback` when the plane is too short.
    ///
    /// Chroma falls back to 128, the neutral point of the colour space, so a truncated plane
    /// desaturates the frame instead of tinting it.
    pub fn byte_at_or(&self, x: usize, y: usize, fallback: u8) -> u8 {
        let offset = y * self.row_stride + x * self.pixel_stride;
        self.data.get(offset).copied().unwrap_or(fallback)
    }
}

/// The three planes of a YUV 4:2:0 frame.
#[derive(Debug, Clone, Copy)]
pub struct YuvPlanes<'a> {
    /// Luma plane, one sample per pixel.
    pub y: Plane<'a>,
    /// Blue-difference chroma plane, one sample per 2×2 block.
    pub u: Plane<'a>,
    /// Red-difference chroma plane, one sample per 2×2 block.
    pub v: Plane<'a>,
}

/// Converts a YUV 4:2:0 frame into packed RGB.
///
/// The conversion follows BT.601 with the studio swing video range, which is what Android's
/// decoders produce.
pub fn yuv420_to_rgb8(width: usize, height: usize, planes: &YuvPlanes<'_>) -> Vec<u8> {
    let mut rgb = Vec::with_capacity(width * height * 3);

    for y in 0..height {
        for x in 0..width {
            let luma = planes.y.byte_at_or(x, y, 0) as i32;
            let blue_diff = planes.u.byte_at_or(x / 2, y / 2, 128) as i32;
            let red_diff = planes.v.byte_at_or(x / 2, y / 2, 128) as i32;

            let c = luma - 16;
            let d = blue_diff - 128;
            let e = red_diff - 128;

            let red = ((298 * c + 409 * e + 128) >> 8).clamp(0, 255) as u8;
            let green = ((298 * c - 100 * d - 208 * e + 128) >> 8).clamp(0, 255) as u8;
            let blue = ((298 * c + 516 * d + 128) >> 8).clamp(0, 255) as u8;

            rgb.push(red);
            rgb.push(green);
            rgb.push(blue);
        }
    }

    rgb
}

#[cfg(test)]
mod tests {
    use super::*;

    /// A frame whose every pixel is the given colour.
    struct FlatFrame {
        width: usize,
        luma: Vec<u8>,
        chroma_u: Vec<u8>,
        chroma_v: Vec<u8>,
    }

    impl FlatFrame {
        fn new(width: usize, height: usize, y: u8, u: u8, v: u8) -> Self {
            Self {
                width,
                luma: vec![y; width * height],
                chroma_u: vec![u; (width / 2) * (height / 2)],
                chroma_v: vec![v; (width / 2) * (height / 2)],
            }
        }

        fn planes(&self) -> YuvPlanes<'_> {
            YuvPlanes {
                y: Plane::new(&self.luma, self.width, 1),
                u: Plane::new(&self.chroma_u, self.width / 2, 1),
                v: Plane::new(&self.chroma_v, self.width / 2, 1),
            }
        }
    }

    #[test]
    fn converts_black() {
        // Black in the studio swing of BT.601: luma at the bottom of its legal range and
        // chroma at the neutral point.
        let frame = FlatFrame::new(2, 2, 16, 128, 128);

        let rgb = yuv420_to_rgb8(2, 2, &frame.planes());

        assert_eq!(rgb, vec![0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0]);
    }

    #[test]
    fn converts_a_colour_below_the_legal_luma_range() {
        // YUV values outside the studio swing are not a real colour, but the conversion still
        // has to produce a stable result rather than wrap around.
        let frame = FlatFrame::new(2, 2, 0, 0, 0);

        let rgb = yuv420_to_rgb8(2, 2, &frame.planes());

        assert_eq!(rgb.len(), 12);
        assert_eq!(rgb[0], 0);
        assert_eq!(rgb[2], 0);
    }

    #[test]
    fn converts_white() {
        let frame = FlatFrame::new(2, 2, 235, 128, 128);

        let rgb = yuv420_to_rgb8(2, 2, &frame.planes());

        assert_eq!(rgb, vec![255; 12]);
    }

    #[test]
    fn converts_red() {
        let frame = FlatFrame::new(2, 2, 82, 90, 240);

        let rgb = yuv420_to_rgb8(2, 2, &frame.planes());

        assert!((rgb[0] as i32 - 255).abs() <= 2, "red was {}", rgb[0]);
        assert!((rgb[1] as i32).abs() <= 3, "green was {}", rgb[1]);
        assert!((rgb[2] as i32).abs() <= 3, "blue was {}", rgb[2]);
    }

    #[test]
    fn converts_green() {
        let frame = FlatFrame::new(2, 2, 145, 54, 34);

        let rgb = yuv420_to_rgb8(2, 2, &frame.planes());

        assert!((rgb[0] as i32).abs() <= 3, "red was {}", rgb[0]);
        assert!((rgb[1] as i32 - 255).abs() <= 2, "green was {}", rgb[1]);
        assert!((rgb[2] as i32).abs() <= 3, "blue was {}", rgb[2]);
    }

    #[test]
    fn converts_blue() {
        let frame = FlatFrame::new(2, 2, 41, 240, 110);

        let rgb = yuv420_to_rgb8(2, 2, &frame.planes());

        assert!((rgb[0] as i32).abs() <= 3, "red was {}", rgb[0]);
        assert!((rgb[1] as i32).abs() <= 3, "green was {}", rgb[1]);
        assert!((rgb[2] as i32 - 255).abs() <= 2, "blue was {}", rgb[2]);
    }

    #[test]
    fn honours_padded_rows() {
        // Four pixels wide, but every row occupies six bytes: two bytes of padding at the end.
        let luma = vec![
            235, 235, 235, 235, 0, 0, //
            235, 235, 235, 235, 0, 0,
        ];
        let chroma = vec![128; 4];
        let planes = YuvPlanes {
            y: Plane::new(&luma, 6, 1),
            u: Plane::new(&chroma, 2, 1),
            v: Plane::new(&chroma, 2, 1),
        };

        let rgb = yuv420_to_rgb8(4, 2, &planes);

        assert_eq!(rgb, vec![255; 24]);
    }

    #[test]
    fn honours_interleaved_chroma() {
        // NV12 style: one buffer holding U and V next to each other, two bytes apart.
        let luma = vec![235; 4];
        let chroma = vec![128u8; 4];
        let planes = YuvPlanes {
            y: Plane::new(&luma, 2, 1),
            u: Plane::new(&chroma, 2, 2),
            v: Plane::new(&chroma[1..], 2, 2),
        };

        let rgb = yuv420_to_rgb8(2, 2, &planes);

        assert_eq!(rgb, vec![255; 12]);
    }

    #[test]
    fn shares_one_chroma_sample_across_a_two_by_two_block() {
        let luma = vec![235u8; 4];
        let chroma_u = vec![90u8];
        let chroma_v = vec![240u8];
        let planes = YuvPlanes {
            y: Plane::new(&luma, 2, 1),
            u: Plane::new(&chroma_u, 1, 1),
            v: Plane::new(&chroma_v, 1, 1),
        };

        let rgb = yuv420_to_rgb8(2, 2, &planes);

        assert_eq!(&rgb[0..3], &rgb[3..6]);
        assert_eq!(&rgb[3..6], &rgb[6..9]);
        assert_eq!(&rgb[6..9], &rgb[9..12]);
    }

    #[test]
    fn a_missing_chroma_plane_falls_back_to_neutral() {
        let luma = vec![235u8; 3];
        let planes = YuvPlanes {
            y: Plane::new(&luma, 2, 1),
            u: Plane::new(&[], 0, 1),
            v: Plane::new(&[], 0, 1),
        };

        let rgb = yuv420_to_rgb8(2, 2, &planes);

        assert_eq!(rgb.len(), 12);
        assert_eq!(&rgb[0..3], &[255, 255, 255]);
    }

    #[test]
    fn a_missing_luma_sample_reads_as_black_instead_of_panicking() {
        let luma = vec![235u8; 3];
        let planes = YuvPlanes {
            y: Plane::new(&luma, 2, 1),
            u: Plane::new(&[], 0, 1),
            v: Plane::new(&[], 0, 1),
        };

        let rgb = yuv420_to_rgb8(2, 2, &planes);

        assert_eq!(&rgb[9..12], &[0, 0, 0]);
    }

    #[test]
    fn produces_three_bytes_per_pixel() {
        let frame = FlatFrame::new(16, 9, 128, 128, 128);

        let rgb = yuv420_to_rgb8(16, 9, &frame.planes());

        assert_eq!(rgb.len(), 16 * 9 * 3);
    }
}
