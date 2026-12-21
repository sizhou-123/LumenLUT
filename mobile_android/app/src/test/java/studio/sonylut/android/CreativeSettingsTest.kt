package studio.sonylut.android
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CreativeSettingsTest {
    @get:Rule val folder=TemporaryFolder()
    @Test fun draggingIsOneUndoAndAnotherGestureIsAnotherStep(){
        val h=EditHistory();val first=SavedSession();h.reset(first)
        h.record(first.copy(exposure=1f),"exposure",1000);h.record(first.copy(exposure=2f),"exposure",1050)
        h.seal();h.record(first.copy(exposure=3f),"exposure",1100)
        assertEquals(2f,h.undo()!!.exposure,0f);assertEquals(first,h.undo());assertFalse(h.canUndo)
        assertEquals(2f,h.redo()!!.exposure,0f)
    }
    @Test fun editingAfterUndoDiscardsRedo(){
        val h=EditHistory();h.reset(SavedSession());h.record(SavedSession(exposure=1f));h.record(SavedSession(exposure=2f));h.undo()
        h.record(SavedSession(saturation=0f));assertFalse(h.canRedo);assertEquals(1f,h.undo()!!.exposure,0f)
    }
    @Test fun selectingAnotherFileClearsHistory(){
        val h=EditHistory();h.reset(SavedSession(photoId="one"));h.record(SavedSession(photoId="one",exposure=1f))
        h.reset(SavedSession(photoId="two"));assertFalse(h.canUndo);assertFalse(h.canRedo)
    }
    @Test fun presetRoundTripRetainsLutAndEveryAdjustment(){
        val dir=folder.newFolder();val store=PresetStore(dir)
        val s=SavedSession(lutId="style.cube",input=1,output=2,strength=.6f,exposure=1f,manualWhiteBalance=true,
            temperature=6400f,tint=-10f,jpegQuality=100,contrast=1.2f,saturation=.8f,
            pipelineVersion=2,vibrance=.4f,colorDensity=.3f)
        store.save("人像",s);val p=PresetStore(dir).entries().single();assertEquals("人像",p.name);assertEquals(s,p.settings)
        store.remove(p.id);assertTrue(store.entries().isEmpty())
        File(dir,"legacy.properties").writeText("name=旧预设\nlut=old.cube\nstrength=0.8\ncontrast=1.1\n")
        val legacy=PresetStore(dir).entries().single()
        assertEquals(1,legacy.settings.pipelineVersion)
        assertEquals(0f,legacy.settings.vibrance,0f)
        assertEquals(0f,legacy.settings.colorDensity,0f)
    }
    @Test fun lutOrganizationPersistsWithoutChangingCubeOrSpaces(){
        val lib=ImportLibrary(folder.newFolder());val f=folder.newFile("test.cube").apply{writeText("original cube")}
        val asset=lib.add(f,"旧名",AssetKind.LUT);lib.saveSession(SavedSession(lutId=asset.id,input=1,output=2))
        lib.updateLut(asset,"人像暖色","人像",true)
        val updated=lib.entries(AssetKind.LUT).single();assertTrue(updated.favorite);assertEquals("人像",updated.category)
        assertEquals("人像暖色",updated.name);assertEquals(1,updated.input);assertEquals(2,updated.output)
        assertEquals("original cube",updated.file.readText())
    }
    @Test fun presetPreservesMultiBrandLogInputSpace(){
        val dir=folder.newFolder();val store=PresetStore(dir)
        val s=SavedSession(lutId="apple.cube",input=9,output=0,pipelineVersion=2)
        store.save("Apple Log",s)
        val loaded=PresetStore(dir).entries().single()
        assertEquals(9,loaded.settings.input)
        assertEquals(0,loaded.settings.output)
    }
}
