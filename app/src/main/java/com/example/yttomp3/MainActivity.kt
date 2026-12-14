private suspend fun downloadAndConvertToMp3(
    context: Context,
    videoUrl: String,
    targetTreeUri: Uri?,
    onProgress: (Float, String) -> Unit
): String = withContext(Dispatchers.IO) {
    YoutubeDL.getInstance().init(context)
    FFmpeg.getInstance().init(context)

    withContext(Dispatchers.Main) {
        onProgress(-1f, "Kontrolujem aktualizáciu yt-dlp...")
    }
    try {
        YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
    } catch (_: Exception) {
    }
