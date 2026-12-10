package studio.sonylut.android
import app.cash.paparazzi.Paparazzi
import app.cash.paparazzi.DeviceConfig
import org.junit.Rule
import org.junit.Test

class CreativeToolsScreenshotTest {
    @get:Rule val paparazzi=Paparazzi(deviceConfig=DeviceConfig.PIXEL_5.copy(locale="zh-rCN"),theme="android:Theme.Material.NoActionBar")
    @Test fun editorWithCreativeTools(){
        val bitmap=fullscreenTestImage()
        paparazzi.snapshot {StudioTheme {StudioEditor(
            EditorState(photoName="DSC01921.ARW",lutName="暖色.cube",raw=true,input=0,output=0,preview=bitmap,originalPreview=bitmap,previewCurrent=true),
            {},{},{},{},{},{},{},{},{},{},{},{},creativeTools={CreativeTools(false,true,true,true,emptyList(),emptyList(),{},{},{},{},{},{},{_,_,_,_->})}
        )}}
    }
}
