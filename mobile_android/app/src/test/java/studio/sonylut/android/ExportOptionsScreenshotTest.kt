package studio.sonylut.android
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test

class ExportOptionsScreenshotTest {
    @get:Rule val paparazzi=Paparazzi(deviceConfig=DeviceConfig.PIXEL_5.copy(locale="zh-rCN"), theme="android:Theme.Material.NoActionBar")
    @Test fun xiaomiSourceAndExportReceipt() {
        paparazzi.snapshot { StudioTheme { Surface {
            ExportOptionsCard(EditorState(jpegQuality=100,
                sourceInfo=SourceFileInfo(9416908,2304,4096,2198446,true),
                lastExport=ExportReceipt(2304,4096,1918214,95)), {})
        } } }
    }
}
