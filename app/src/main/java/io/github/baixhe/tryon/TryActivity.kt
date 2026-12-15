package io.github.baixhe.tryon

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.*
import top.yukonga.miuix.kmp.basic.*

class TryActivity:ComponentActivity() {
    companion object { var anchors:List<XY>?=null; var avatar:Bitmap?=null; var garment:Bitmap?=null }
    private var person by mutableStateOf<Bitmap?>(null)
    private var shirt by mutableStateOf<Bitmap?>(null)
    private var result by mutableStateOf<Bitmap?>(null)
    private var pose:List<XY>?=null
    private var display by mutableStateOf<Bitmap?>(null)
    private var message by mutableStateOf("")
    private var running by mutableStateOf(false)
    private var widthRatio by mutableFloatStateOf(.5f)
    private var lengthRatio by mutableFloatStateOf(.5f)
    private val wardrobe by lazy { Wardrobe(this) }
    private fun <T> job(label:String,work:()->T,done:(T)->Unit) {
        if(running) return
        running=true
        message=label
        Thread {
            val task=runCatching(work)
            runOnUiThread {
                if(isDestroyed || isFinishing) return@runOnUiThread
                running=false
                task.onSuccess(done).onFailure {
                    message=if(it is IllegalArgumentException && (it.message?.firstOrNull()?.code ?: 0)>255)
                        it.message.orEmpty() else "处理失败，请用清晰正面照与透明背景的上衣图片重试。"
                }
            }
        }.start()
    }
    private fun pick(code:Int) {
        if(!running) startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),code)
    }
    private fun showInputs() {
        result=null
        display=shirt ?: person
        message=when {
            shirt==null -> "选择一张上衣平铺图，纯色背景可使用去底功能。"
            person==null -> "可先存入衣橱，或选择一张露出双肩和胯部的正面照。"
            else -> "先快速贴合调整宽长，再用本地模型修补衣缘。"
        }
    }
    private fun save() {
        if(result==null || running) return
        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("image/png")
            .putExtra(Intent.EXTRA_TITLE,"TryOn-${System.currentTimeMillis()}.png"),3)
    }
    @Composable private fun Tile(bm:Bitmap?,text:String,code:Int,modifier:Modifier) {
        Card(modifier.clickable(enabled=!running) { pick(code) },insideMargin=DpSize(12.dp,8.dp)) {
            Row(Modifier.height(48.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                if(bm!=null) Image(bm.asImageBitmap(),text,Modifier.size(44.dp))
                else Text("＋",fontSize=22.sp)
                Text((if(bm==null) "选择" else "更换")+text,fontSize=15.sp)
            }
        }
    }
    override fun onCreate(state:Bundle?) {
        applyLite()
        super.onCreate(state)
        person=avatar; shirt=garment; pose=anchors; anchors=null
        avatar=null; garment=null
        showInputs()
        setContent {
            Lite {
                Heading("离线试穿","ON DEVICE", "返回"){ finish() }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    Tile(person,"人像",1,Modifier.weight(1f))
                    Tile(shirt,"上衣",2,Modifier.weight(1f))
                }
                Card(Modifier.fillMaxWidth().weight(1f),cornerRadius=24.dp) {
                    Box(Modifier.fillMaxSize().padding(8.dp),contentAlignment=Alignment.Center) {
                        val bm=display
                        if(bm!=null) Image(bm.asImageBitmap(),"试衣预览",Modifier.fillMaxSize())
                        else Note("选择人像与上衣开始试穿")
                        if(running) Box(Modifier.fillMaxSize().background(top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.surface.copy(alpha=.87f)),contentAlignment=Alignment.Center) {
                            Text("正在本机处理…",fontSize=16.sp)
                        }
                    }
                }
                Column(Modifier.heightIn(max=if(androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp<560) 118.dp else 302.dp)
                    .verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    Note(message)
                    if(result!=null) Group(listOf("原图","结果","保存 PNG"),if(display===person) 0 else 1) { i->
                        if(!running) when(i) { 0->display=person; 1->display=result; else->save() }
                    }
                    Group(listOf("衣橱","去底","收藏","手动叠图")) { i->
                        val b=shirt
                        if(!running) when(i) {
                            0->wardrobe.open { shirt=it; showInputs() }
                            1->if(b!=null) job("正在移除背景",{removeBackdrop(b)}) { shirt=it; showInputs() } else message="请先选择上衣"
                            2->if(b!=null) wardrobe.add(b) else message="请先选择上衣"
                            else->startActivity(Intent(this@TryActivity,MainActivity::class.java))
                        }
                    }
                    if(person!=null && shirt!=null) {
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Note("宽")
                            Slider(modifier=Modifier.weight(1f),progress=widthRatio,enabled=!running) { widthRatio=it }
                            Note("长")
                            Slider(modifier=Modifier.weight(1f),progress=lengthRatio,enabled=!running) { lengthRatio=it }
                        }
                        Note("调整后重新点选贴合或生成")
                    }
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    Button("快速贴合",{local(false)},modifier=Modifier.weight(1f),enabled=!running,submit=true,cornerRadius=25.dp)
                    Button("本地生成",{local(true)},modifier=Modifier.weight(1f),enabled=!running,cornerRadius=25.dp)
                }
            }
        }
        if(state==null) {
            if(intent.getBooleanExtra("add",false)) pick(2)
            else if(person==null) pick(1)
        }
    }
    override fun onActivityResult(code:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(code,resultCode,data)
        if(resultCode!=RESULT_OK) return
        val uri=data?.data ?: return
        if(code==3) {
            val image=result ?: return
            job("正在保存",{
                check(contentResolver.openOutputStream(uri)?.use { image.compress(Bitmap.CompressFormat.PNG,100,it) }==true)
            }) { message="已保存 PNG" }
        } else job("读取中",{
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver,uri)) { dec,info,_ ->
                dec.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
                val s=minOf(1.0,1600.0/maxOf(info.size.width,info.size.height))
                dec.setTargetSize(maxOf(1,(info.size.width*s).toInt()),maxOf(1,(info.size.height*s).toInt()))
            }
        }) {
            if(code==1) { person=it; pose=null } else shirt=it
            showInputs()
        }
    }
    private fun ready():Boolean {
        if(person!=null && shirt!=null) return true
        message="请先选择人像和衣服"
        return false
    }
    private fun local(generate:Boolean) {
        if(!ready()) return
        val a=person!!; val b=shirt!!
        val fit=.6f+.8f*widthRatio
        val length=.82f+.8f*lengthRatio
        result=null
        display=person
        val startTime=android.os.SystemClock.elapsedRealtime()
        job(if(generate) "本机识别并生成衣缘，首次加载请稍候…" else "本机识别肩部和髋部…",{
            require(b.hasAlpha() && listOf(0,b.width-1).any { x-> Color.alpha(b.getPixel(x,0))<128 }) { "离线试穿需要透明背景的上衣 PNG" }
            val points=pose ?: landmarks(a)
            points to if(generate) fuse(applicationContext,a,b,points,fit,length) else dress(a,b,points,fit,length)
        }) {
            pose=it.first
            result=it.second
            display=result
            message=if(generate) "本机耗时 ${android.os.SystemClock.elapsedRealtime()-startTime} ms · 光影适配及衣缘重绘完成" else "离线贴合预览 · 可调整宽长后重新贴合"
        }
    }
}
