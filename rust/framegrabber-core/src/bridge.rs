//! The JNI surface the Android app calls.
//!
//! Only compiled for Android; the engine itself is plain Rust and is tested on the host.

use jni::objects::{JByteArray, JClass, JLongArray};
use jni::sys::{jbyteArray, jint, jlong, jlongArray};
use jni::JNIEnv;

use crate::jpeg::{encode_jpeg, estimate_jpeg_bytes};
use crate::naming::frame_file_name;
use crate::rotation::Rotation;
use crate::sampling::SamplingPlan;
use crate::selection::select_frames;
use crate::yuv::{Plane, YuvPlanes};

/// Reports the timestamps to capture for a video of the given duration.
///
/// Returns an empty array when the request is out of range.
#[no_mangle]
pub extern "system" fn Java_com_framegrabber_app_core_RustBridge_nativePlanTargets<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    duration_us: jlong,
    interval_ms: jlong,
) -> jlongArray {
    let targets = match SamplingPlan::new(duration_us.max(0) as u64, interval_ms.max(0) as u64) {
        Ok(plan) => plan.targets(),
        Err(_) => Vec::new(),
    };

    let values: Vec<jlong> = targets.into_iter().map(|target| target as jlong).collect();
    match new_long_array(&mut env, &values) {
        Ok(array) => array.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

/// Chooses the frame that represents each requested timestamp.
///
/// Returns the presentation timestamp of the chosen frame for every request, in order.
#[no_mangle]
pub extern "system" fn Java_com_framegrabber_app_core_RustBridge_nativeSelectFrames<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    sample_pts: JLongArray<'local>,
    targets: JLongArray<'local>,
) -> jlongArray {
    let samples = match read_long_array(&mut env, &sample_pts) {
        Ok(values) => values,
        Err(_) => return std::ptr::null_mut(),
    };
    let requested = match read_long_array(&mut env, &targets) {
        Ok(values) => values,
        Err(_) => return std::ptr::null_mut(),
    };

    let samples: Vec<u64> = samples.into_iter().map(|value| value.max(0) as u64).collect();
    let requested: Vec<u64> = requested.into_iter().map(|value| value.max(0) as u64).collect();

    let selections = select_frames(&samples, &requested);
    let values: Vec<jlong> = selections
        .into_iter()
        .map(|selection| selection.sample_us as jlong)
        .collect();

    match new_long_array(&mut env, &values) {
        Ok(array) => array.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

/// Converts one decoded frame into a JPEG.
///
/// The three planes are passed with their own strides so the caller can describe whatever
/// layout the device's decoder produced.
#[no_mangle]
pub extern "system" fn Java_com_framegrabber_app_core_RustBridge_nativeEncodeFrame<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    y_plane: JByteArray<'local>,
    u_plane: JByteArray<'local>,
    v_plane: JByteArray<'local>,
    width: jint,
    height: jint,
    y_row_stride: jint,
    y_pixel_stride: jint,
    u_row_stride: jint,
    u_pixel_stride: jint,
    v_row_stride: jint,
    v_pixel_stride: jint,
    rotation_degrees: jint,
    quality: jint,
) -> jbyteArray {
    if width <= 0 || height <= 0 {
        throw(&mut env, "java/lang/IllegalArgumentException", "the frame has no size");
        return std::ptr::null_mut();
    }

    let luma = match read_byte_array(&mut env, &y_plane) {
        Ok(bytes) => bytes,
        Err(_) => return std::ptr::null_mut(),
    };
    let blue_diff = match read_byte_array(&mut env, &u_plane) {
        Ok(bytes) => bytes,
        Err(_) => return std::ptr::null_mut(),
    };
    let red_diff = match read_byte_array(&mut env, &v_plane) {
        Ok(bytes) => bytes,
        Err(_) => return std::ptr::null_mut(),
    };

    let planes = YuvPlanes {
        y: Plane::new(&luma, y_row_stride.max(0) as usize, y_pixel_stride.max(1) as usize),
        u: Plane::new(&blue_diff, u_row_stride.max(0) as usize, u_pixel_stride.max(1) as usize),
        v: Plane::new(&red_diff, v_row_stride.max(0) as usize, v_pixel_stride.max(1) as usize),
    };

    let rgb = crate::yuv::yuv420_to_rgb8(width as usize, height as usize, &planes);
    let rotation = Rotation::from_degrees(rotation_degrees);
    let (rgb, width, height) = crate::rotation::rotate_rgb(
        &rgb,
        width as u32,
        height as u32,
        rotation,
    );

    match encode_jpeg(&rgb, width, height, quality.clamp(1, 100) as u8) {
        Ok(encoded) => match env.byte_array_from_slice(&encoded) {
            Ok(array) => array.into_raw(),
            Err(error) => {
                throw(&mut env, "java/lang/IllegalStateException", &error.to_string());
                std::ptr::null_mut()
            }
        },
        Err(error) => {
            throw(&mut env, "java/lang/IllegalStateException", &error.to_string());
            std::ptr::null_mut()
        }
    }
}

/// Names one output file.
#[no_mangle]
pub extern "system" fn Java_com_framegrabber_app_core_RustBridge_nativeFrameFileName<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    index: jint,
    pts_us: jlong,
) -> jni::objects::JString<'local> {
    let name = frame_file_name(index.max(0) as usize, pts_us.max(0) as u64);
    match env.new_string(name) {
        Ok(value) => value,
        Err(_) => env.new_string("").expect("an empty string is always valid"),
    }
}

/// Estimates how much space an extraction will need.
#[no_mangle]
pub extern "system" fn Java_com_framegrabber_app_core_RustBridge_nativeEstimateBytes<'local>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
    width: jint,
    height: jint,
    quality: jint,
) -> jlong {
    estimate_jpeg_bytes(width.max(0) as u32, height.max(0) as u32, quality.clamp(1, 100) as u8) as jlong
}

/// The version of the engine, so the app can report what it is running.
#[no_mangle]
pub extern "system" fn Java_com_framegrabber_app_core_RustBridge_nativeVersion<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jni::objects::JString<'local> {
    env.new_string(env!("CARGO_PKG_VERSION"))
        .expect("a version string is always valid")
}

fn read_long_array(env: &mut JNIEnv<'_>, array: &JLongArray<'_>) -> Result<Vec<i64>, jni::errors::Error> {
    let length = env.get_array_length(array)?;
    let mut values = vec![0i64; length as usize];
    env.get_long_array_region(array, 0, &mut values)?;
    Ok(values)
}

fn read_byte_array(env: &mut JNIEnv<'_>, array: &JByteArray<'_>) -> Result<Vec<u8>, jni::errors::Error> {
    let length = env.get_array_length(array)?;
    let mut values = vec![0i8; length as usize];
    env.get_byte_array_region(array, 0, &mut values)?;
    Ok(values.into_iter().map(|value| value as u8).collect())
}

fn new_long_array<'local>(
    env: &mut JNIEnv<'local>,
    values: &[jlong],
) -> Result<jni::objects::JLongArray<'local>, jni::errors::Error> {
    let array = env.new_long_array(values.len() as jint)?;
    env.set_long_array_region(&array, 0, values)?;
    Ok(array)
}

fn throw(env: &mut JNIEnv<'_>, class: &str, message: &str) {
    let _ = env.throw_new(class, message);
}
