# The Rust engine is reached only through JNI; its symbols are resolved by name.
-keep class com.framegrabber.app.core.RustBridge { *; }
