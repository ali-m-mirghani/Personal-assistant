package com.personal.assistant.local

/** JNI entry points of whisper_jni.cpp. They live in the same library as llama.cpp (one shared ggml). */
object WhisperBridge {
    external fun nativeReset()
    external fun nativeCancel()
    external fun nativeTranscribe(path: ByteArray, pcm: FloatArray, language: ByteArray, threads: Int, fast: Boolean): ByteArray?
}

/**
 * The speech models the user may download or import (phase 12). Sizes and SHA-256 are those of the files in
 * huggingface.co/ggerganov/whisper.cpp; a file that does not match is never loaded.
 */
object WhisperCatalog {
    private const val BASE_URL = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/"

    private fun spec(name: String, file: String, size: Long, sha: String) = ModelSpec(
        tier = Tier.S, name = name, role = "stt", format = "ggml", file = file, url = BASE_URL + file,
        sizeBytes = size, sha256 = sha, license = "mit", nCtx = 0, assistantPrefix = "",
    )

    val base = spec("Whisper base (q5_1)", "ggml-base-q5_1.bin", 59_707_625L,
        "422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898")
    val small = spec("Whisper small (q5_1)", "ggml-small-q5_1.bin", 190_085_487L,
        "ae85e4a935d7a567bd102fe55afc16bb595bdb618e11b2fc7591bc08120411bb")
    val medium = spec("Whisper medium (q5_0)", "ggml-medium-q5_0.bin", 539_212_467L,
        "19fea4b380c3a618ec4723c3eef2eb785ffba0d0538cf43f8f235e7b3b34220f")
    val turbo = spec("Whisper large-v3-turbo (q5_0)", "ggml-large-v3-turbo-q5_0.bin", 574_041_195L,
        "394221709cd5ad1f40c46e6031ca61bce88931e6e088c188294c6d5a55ffa7e2")

    val all = listOf(base, small, medium, turbo)

    fun byFile(file: String): ModelSpec? = all.firstOrNull { it.file == file }

    /** Phones report a bit less than the box says, so the limits sit below 4 and 8 GB. */
    fun recommended(totalMemMb: Long): ModelSpec = if (totalMemMb < 3 * 1024) base else small

    fun suitsPhone(spec: ModelSpec, totalMemMb: Long): Boolean = when (spec.file) {
        medium.file -> totalMemMb >= 5 * 1024
        turbo.file -> totalMemMb >= 7 * 1024
        else -> true
    }

    /** Memory needed while transcribing. ESTIMATES (upper side), not measured on a phone. */
    fun memoryNeedMb(spec: ModelSpec): Long = when (spec.file) {
        base.file -> 400
        small.file -> 850
        medium.file -> 1700
        else -> 2000
    }

    /** Free memory that must remain while the speech model is loaded. */
    const val MIN_FREE_MB = 300L

    fun fits(spec: ModelSpec, availMb: Long, lowMemory: Boolean): Boolean =
        !lowMemory && availMb - memoryNeedMb(spec) >= MIN_FREE_MB
}
