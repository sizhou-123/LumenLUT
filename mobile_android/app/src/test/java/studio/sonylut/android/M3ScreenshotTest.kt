package studio.sonylut.android

import android.graphics.Bitmap
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test

class M3ScreenshotTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig=DeviceConfig.PIXEL_5.copy(locale="zh-rCN"),
        theme="android:Theme.Material.NoActionBar")
    private fun snapshot(state: EditorState) {
        paparazzi.snapshot { StudioTheme {
            StudioEditor(state, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
        } }
    }
    @Test fun comparisonReady() {
        val bitmap=Bitmap.createBitmap(360,240,Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(0xff8eabb1.toInt())
        snapshot(EditorState(photoName="合成色块.ARW",lutName="film.cube",raw=true,input=1,output=2,
            preview=bitmap,originalPreview=bitmap,previewCurrent=true,status="预览已更新，可长按画面查看原图"))
    }
    @Test fun exportFailureWithRetry() {
        snapshot(EditorState(photoName="a.jpg",lutName="film.cube",input=0,output=0,
            status="处理失败：手机空间不足，请清理空间后重试",retryLabel="重试保存全尺寸照片"))
    }
    @Test fun exportingWithCancel() {
        snapshot(EditorState(photoName="a.ARW",lutName="film.cube",raw=true,input=1,output=2,
            busy=true,status="正在处理全分辨率照片，可取消"))
    }
}
