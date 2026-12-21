package studio.sonylut.android

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.AtomicMoveNotSupportedException
import java.util.Properties
import java.util.UUID

internal class EditHistory(private val limit: Int = 60) {
    private val states=mutableListOf<SavedSession>()
    private var index=0
    private var lastKey: String?=null
    private var lastTime=0L
    val canUndo get()=index>0
    val canRedo get()=index<states.lastIndex
    fun reset(value: SavedSession) {states.clear();states.add(value);index=0;seal()}
    fun seal(){lastKey=null}
    fun record(value: SavedSession,key: String?=null,time: Long=System.nanoTime()/1000000) {
        if(states.isEmpty()){reset(value);return}
        if(states[index]==value)return
        val merge=key!=null && key==lastKey && time-lastTime in 0..700 && index>0 && !canRedo
        while(states.lastIndex>index)states.removeAt(states.lastIndex)
        if(merge)states[index]=value else {states.add(value);index++}
        if(states.size>limit+1){states.removeAt(0);index--}
        lastKey=key;lastTime=time
    }
    fun undo(): SavedSession? {seal();return if(canUndo)states[--index] else null}
    fun redo(): SavedSession? {seal();return if(canRedo)states[++index] else null}
}

data class PersonalPreset(val id: String,val name: String,val settings: SavedSession)

internal class PresetStore(private val directory: File) {
    private val fields=listOf("lut","input","output","strength","exposure","manual","temperature","tint","quality","contrast","saturation","version","vibrance","colorDensity")
    @Synchronized fun entries(): List<PersonalPreset> = directory.listFiles().orEmpty().filter{it.extension=="properties"}.mapNotNull { file ->
        runCatching {
            val p=Properties().apply{file.inputStream().use{load(it)}}
            fun number(k:String,d:Float,r:ClosedFloatingPointRange<Float>)=p.getProperty(k)?.toFloatOrNull()?.takeIf{it.isFinite()}?.coerceIn(r)?:d
            val phaseB=readPhaseBProperties(p,isLegacyFile=true)
            val phaseD=readPhaseDProperties(p)
            PersonalPreset(file.nameWithoutExtension,p.getProperty("name")?:"未命名预设",SavedSession(
                lutId=p.getProperty("lut")?.takeIf{it.isNotBlank()},input=p.getProperty("input")?.toIntOrNull()?.takeIf{it in ColorSpaces.VALID_INPUT_IDS},
                output=p.getProperty("output")?.toIntOrNull()?.takeIf{it in ColorSpaces.VALID_OUTPUT_IDS},strength=number("strength",1f,0f..1f),
                exposure=number("exposure",0f,-16f..16f),manualWhiteBalance=p.getProperty("manual")=="true",
                temperature=number("temperature",5500f,2000f..10000f),tint=number("tint",0f,-100f..100f),
                jpegQuality=p.getProperty("quality")?.toIntOrNull()?.takeIf{it in listOf(95,98,100)}?:95,
                contrast=number("contrast",1f,.5f..1.5f),saturation=number("saturation",1f,0f..2f),
                pipelineVersion=p.getProperty("version")?.toIntOrNull()?.takeIf{it in listOf(1,2)}?:1,
                vibrance=number("vibrance",0f,-1f..1f),colorDensity=number("colorDensity",0f,0f..1f),
                highlightRolloff=phaseB.highlightRolloff,gamutCompression=phaseB.gamutCompression,
                highlights=phaseB.highlights,shadows=phaseB.shadows,
                memoryHsl=phaseB.memoryHsl,masks=phaseB.masks,filmEffects=phaseD,
                hiddenParams=decodeHiddenParams(p.getProperty("hiddenParams"))))
        }.getOrNull()
    }.sortedBy{it.name}
    @Synchronized fun save(name:String,s:SavedSession) {
        require(name.trim().isNotEmpty() && name.trim().length<=60){"预设名称需要 1～60 个字"}
        check(directory.isDirectory||directory.mkdirs())
        val p=Properties();p.setProperty("name",name.trim())
        val values=listOf(s.lutId,s.input,s.output,s.strength,s.exposure,s.manualWhiteBalance,s.temperature,s.tint,s.jpegQuality,s.contrast,s.saturation,s.pipelineVersion.coerceIn(1,2),s.vibrance,s.colorDensity)
        fields.zip(values).forEach{(k,v)->p.setProperty(k,v?.toString().orEmpty())}
        writePhaseBProperties(p,s)
        writePhaseDProperties(p,s.filmEffects)
        if(s.hiddenParams.isNotEmpty()){p.setProperty("hiddenParams",encodeHiddenParams(s.hiddenParams))}
        val target=File(directory,"${UUID.randomUUID()}.properties");val temp=File(directory,"${target.name}.tmp")
        try {
            FileOutputStream(temp).use{p.store(it,null);it.fd.sync()}
            try{Files.move(temp.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE)}
            catch(_:AtomicMoveNotSupportedException){Files.move(temp.toPath(),target.toPath())}
        }finally{temp.delete()}
    }
    @Synchronized fun remove(id:String){require(id.matches(Regex("[a-fA-F0-9-]{36}")));File(directory,"$id.properties").delete()}
}
