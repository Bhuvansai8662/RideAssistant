// Gets the offline voice model ready.
//
// The model (about 54 MB) is packed inside the app (assets/vosk-model). Android cannot read
// it directly from there, so the first time we copy it to the phone's private storage, and
// after that we just open it. Loading it takes a second or two, so do this off the main thread.
package com.rideassistant.voice

import android.content.Context
import android.content.res.AssetManager
import org.vosk.Model
import java.io.File

object VoskModelStore {

    private const val ASSET_FOLDER = "vosk-model"
    private const val DONE_MARKER = ".copied-small-en-in-0.4"

    private var model: Model? = null

    @Synchronized
    fun load(context: Context): Model {
        model?.let { return it }

        val folder = File(context.filesDir, ASSET_FOLDER)
        if (!File(folder, DONE_MARKER).exists()) {
            check(!context.assets.list(ASSET_FOLDER).isNullOrEmpty()) {
                "The voice model is missing from the app. Run scripts/get-voice-model.ps1 and rebuild."
            }
            folder.deleteRecursively()
            copyFromAssets(context.assets, ASSET_FOLDER, folder)
            File(folder, DONE_MARKER).createNewFile()
        }
        return Model(folder.absolutePath).also { model = it }
    }

    /** Frees the memory the model uses. It is loaded again the next time Ride Mode starts. */
    @Synchronized
    fun release() {
        model?.close()
        model = null
    }

    private fun copyFromAssets(assets: AssetManager, assetPath: String, target: File) {
        val children = assets.list(assetPath).orEmpty()
        if (children.isEmpty()) {
            assets.open(assetPath).use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
        } else {
            target.mkdirs()
            children.forEach { copyFromAssets(assets, "$assetPath/$it", File(target, it)) }
        }
    }
}
