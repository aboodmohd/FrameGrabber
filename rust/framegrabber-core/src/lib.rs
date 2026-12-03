//! Frame sampling engine.
//!
//! The crate is split into pure, host-testable modules plus a thin JNI bridge that is only
//! compiled for Android:
//!
//! * [`sampling`] — turns a duration and an interval into the list of timestamps to capture.
//! * [`selection`] — maps each requested timestamp onto the nearest available video frame.
//! * [`yuv`] — converts decoded YUV 4:2:0 pixels into RGB.
//! * [`jpeg`] — encodes RGB pixels as JPEG.
//! * [`naming`] — names the output files after their index and timecode.

pub mod jpeg;
pub mod naming;
pub mod rotation;
pub mod sampling;
pub mod selection;
pub mod yuv;

#[cfg(target_os = "android")]
pub mod bridge;
