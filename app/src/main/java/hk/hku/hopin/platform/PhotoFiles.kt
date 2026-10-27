package hk.hku.hopin.platform

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.util.UUID

object PhotoFiles {
    /** Destination for TakePicture; the caller accepts evidence after a successful result. */
    fun create(context: Context): Uri {
        val userId = ((context.applicationContext as hk.hku.hopin.HopInApplication).auth.status.value as? hk.hku.hopin.data.AuthStatus.SignedIn)?.userId
            ?: throw IOException("Sign in to take a photo")
        val directory = File(context.filesDir, "photos/$userId")
        if (!directory.isDirectory && !directory.mkdirs()) {
            throw IOException("Photo storage is unavailable")
        }
        val file = File(directory, "${UUID.randomUUID()}.jpg")
        if (!file.createNewFile()) throw IOException("Photo destination could not be created")
        return FileProvider.getUriForFile(context, "${context.packageName}.photos", file)
    }

    /** Resolves this app's private photo URI to the path retained in local evidence. */
    fun localPath(context: Context, uri: Uri): String {
        require(uri.scheme == "content" && uri.authority == "${context.packageName}.photos") {
            "Photo URI must belong to this app"
        }
        val parts = uri.pathSegments
        require(parts.size in 2..3 && parts[0] == "checkins") { "Invalid photo URI" }
        val name = parts.last()
        require(name.endsWith(".jpg") &&
            runCatching { UUID.fromString(name.removeSuffix(".jpg")).toString() }.getOrNull() ==
            name.removeSuffix(".jpg")) { "Invalid photo filename" }
        val folder = if (parts.size == 3) {
            val owner = parts[1]
            require(runCatching { UUID.fromString(owner).toString() }.getOrNull() == owner)
            "photos/$owner"
        } else "photos"
        val directory = File(context.filesDir, folder).canonicalFile
        val file = File(directory, name).canonicalFile
        require(file.parentFile == directory) { "Invalid photo path" }
        return file.path
    }
}
