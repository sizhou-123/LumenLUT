package studio.sonylut.android
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BundledLutTest {
    @get:Rule val folder=TemporaryFolder()
    private val id="builtin-123abc.cube"
    @Test fun firstInstallIsAvailableAndSubsequentLaunchDoesNotReadAssetAgain(){
        val root=folder.newFolder();val lib=ImportLibrary(root);var reads=0
        repeat(2){ImportLibrary(root).installBundledLut(id,"内置风格","内置"){reads++;"cube bytes".byteInputStream()}}
        assertEquals(1,reads);assertEquals("cube bytes",lib.entries(AssetKind.LUT).single().file.readText())
    }
    @Test fun userNamesCategoriesAndFavoritesSurviveUpgradeAndRestore(){
        val lib=ImportLibrary(folder.newFolder())
        lib.installBundledLut(id,"原名","内置"){"cube".byteInputStream()}
        lib.updateLut(lib.entries(AssetKind.LUT).single(),"我的人像","人像",true)
        lib.installBundledLut(id,"更新包原名","内置",true){error("Existing LUT must not be overwritten")}
        val item=lib.entries(AssetKind.LUT).single();assertEquals("我的人像",item.name);assertEquals("人像",item.category);assertTrue(item.favorite)
    }
    @Test fun deletedBuiltinStaysDeletedUntilExplicitRestoreAndUsesStableId(){
        val lib=ImportLibrary(folder.newFolder());lib.installBundledLut(id,"内置","内置"){"cube".byteInputStream()}
        lib.remove(lib.entries(AssetKind.LUT).single())
        lib.installBundledLut(id,"内置","内置"){error("Do not reinstall on every launch")}
        assertTrue(lib.entries(AssetKind.LUT).isEmpty())
        lib.installBundledLut(id,"内置","内置",true){"cube".byteInputStream()}
        assertEquals(id,lib.entries(AssetKind.LUT).single().id)
    }
    @Test fun failedCopyDoesNotPublishAnEntryAndCanRetry(){
        val lib=ImportLibrary(folder.newFolder())
        try{lib.installBundledLut(id,"内置","内置"){throw java.io.IOException("failure")};fail()}catch(_:java.io.IOException){}
        assertTrue(lib.entries(AssetKind.LUT).isEmpty())
        lib.installBundledLut(id,"内置","内置"){"cube".byteInputStream()};assertEquals(1,lib.entries(AssetKind.LUT).size)
    }
}
