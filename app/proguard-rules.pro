# onnxruntime-android's consumer proguard rules omit core JNI classes looked up by libonnxruntime4j_jni.so
# via FindClass/GetMethodID (such as TensorInfo, NodeInfo, OrtException, OnnxTensor, OnnxValue).
-keep class ai.onnxruntime.** { *; }
