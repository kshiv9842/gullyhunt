package com.gullyhunt.app.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File

/**
 * Camera-only photo (never the gallery). The temp file is decoded into memory and deleted at
 * once. Returns a function that asks for the camera permission if needed, then opens it.
 */
@Composable
fun rememberInAppCamera(onPhoto: (Bitmap) -> Unit): () -> Unit {
    val context = LocalContext.current
    var file by remember { mutableStateOf<File?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = file
        file = null
        val bmp = if (ok && f != null) runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull() else null
        f?.delete()
        if (bmp != null) onPhoto(bmp)
    }
    val launch = {
        val dir = File(context.cacheDir, "checkins").apply { mkdirs() }
        val f = File(dir, "cam_${System.currentTimeMillis()}.jpg")
        file = f
        camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f))
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launch()
    }
    return {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) launch()
        else permission.launch(Manifest.permission.CAMERA)
    }
}
