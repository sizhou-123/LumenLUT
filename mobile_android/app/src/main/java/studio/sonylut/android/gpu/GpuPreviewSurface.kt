package studio.sonylut.android.gpu

import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

@Composable
internal fun GpuPreviewSurface(
    controller: GpuPreviewController,
    modifier: Modifier = Modifier
) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            TextureView(context).apply {
                isOpaque = false
                surfaceTextureListener = controller
            }
        },
        update = { view ->
            if (view.surfaceTextureListener !== controller) {
                view.surfaceTextureListener = controller
            }
        }
    )
}
