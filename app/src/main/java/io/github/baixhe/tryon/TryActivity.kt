package io.github.baixhe.tryon

import android.app.*
import android.content.*
import android.graphics.*
import android.os.Bundle
import android.text.InputType
import android.view.*
import android.widget.*


class TryActivity:Activity() {
    companion object { var avatar:Bitmap?=null }
    private var person:Bitmap?=null
    private var shirt:Bitmap?=null
    private var result:Bitmap?=null
    private var pose:List<XY>?=null
    private lateinit var view:ImageView
    private lateinit var status:TextView
    private lateinit var inputs:LinearLayout
    private lateinit var adjust:LinearLayout
    private var useGan=false
    private var fit=1f
    private var length=1.22f
    private val wardrobe by lazy { Wardrobe(this) }
    private val editor=Editor()
    private val buttons=mutableListOf<Button>()
    private val prefs by lazy { getSharedPreferences("editor",MODE_PRIVATE) }
    private fun LinearLayout.action(text:String,block:()->Unit) {
        val b=Button(context).apply { this.text=text; textSize=14f; setPadding(0,0,0,0); setOnClickListener { block() } }
        buttons.add(b)
        addView(b,LinearLayout.LayoutParams(0,-2,1f))
    }
    private fun busy(on:Boolean,msg:String) {
        buttons.forEach { it.isEnabled=!on }
        status.text=msg
    }
    private fun <T> job(message:String,work:()->T,done:(T)->Unit) {
        busy(true,message)
        Thread {
            val task=runCatching(work)
            runOnUiThread {
                if(isFinishing || isDestroyed) return@runOnUiThread
                busy(false,"")
                task.onSuccess(done).onFailure {
                    status.text=if(it is IllegalArgumentException && it.message?.firstOrNull()?.code?.let { c->c>255 }==true)
                        it.message else "处理失败，请检查图片、网络或模型配置。不会自动重试。"
                }
            }
        }.start()
    }
    private fun pick(id:Int) {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),id)
    }
    private fun showInputs() {
        inputs.removeAllViews()
        listOf(person,shirt).forEachIndexed { index,bm->
            inputs.addView(ImageView(this).apply {
                setImageBitmap(bm)
                contentDescription=if(index==0) "人像" else "服装"
                setOnClickListener { if(bm!=null) view.setImageBitmap(bm) }
            },LinearLayout.LayoutParams(0,-1,1f))
        }
        result=null
        adjust.visibility=View.GONE
        view.setImageBitmap(person ?: shirt)
        status.text="本地两种模式用透明短袖 PNG。快速贴合后可点本地生成修补接缝。云端支持商品照。"
    }
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        root.setOnApplyWindowInsetsListener { v,i->
            v.setPadding(i.systemWindowInsetLeft+18,i.systemWindowInsetTop,i.systemWindowInsetRight+18,i.systemWindowInsetBottom)
            i
        }
        fun row(block:LinearLayout.()->Unit) { root.addView(LinearLayout(this).apply(block)) }
        row {
            action("选人像"){ pick(1) }
            action("选衣服"){ pick(2) }
            action("衣橱"){ wardrobe.open { shirt=it; showInputs() } }
            action("存入衣橱"){ shirt?.let { wardrobe.add(it) } ?: run { status.text="请先选衣服" } }
            action("去底"){
                val b=shirt
                if(b==null) status.text="请先选择纯色背景服装图"
                else job("正在去除纯色背景",{ removeBackdrop(b) }) { shirt=it; showInputs(); view.setImageBitmap(it) }
            }
        }
        inputs=LinearLayout(this)
        root.addView(inputs,-1,(60*resources.displayMetrics.density).toInt())
        view=ImageView(this)
        root.addView(view,LinearLayout.LayoutParams(-1,0,1f))
        status=TextView(this)
        root.addView(status)
        adjust=LinearLayout(this)
        root.addView(adjust)
        fun slider(title:String,initial:Int,applyValue:(Float)->Unit) {
            adjust.addView(TextView(this).apply { text=title })
            adjust.addView(SeekBar(this).apply {
                max=100
                progress=initial
                setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(b:SeekBar,p:Int,user:Boolean) { applyValue(p/100f) }
                    override fun onStartTrackingTouch(b:SeekBar) {}
                    override fun onStopTrackingTouch(b:SeekBar) { local(useGan) }
                })
            },LinearLayout.LayoutParams(0,-2,1f))
        }
        slider("宽",50){ fit=.6f+.8f*it }
        slider("长",50){ length=.82f+.8f*it }
        row {
            action("快速贴合"){ local(false) }
            action("本地生成"){ local(true) }
            action("云端生成"){ cloud() }
        }
        row {
            action("手动叠图"){ startActivity(Intent(this@TryActivity,MainActivity::class.java)) }
            action("看原图"){ view.setImageBitmap(person) }
            action("看结果"){ result?.let(view::setImageBitmap) }
            action("保存结果"){
                if(result!=null) startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("image/png")
                    .putExtra(Intent.EXTRA_TITLE,"TryOn-${System.currentTimeMillis()}.png"),3)
                else status.text="请先完成试穿"
            }
        }
        setContentView(root)
        if(intent.getBooleanExtra("avatar",false)) person=avatar
        avatar=null
        showInputs()
        if(person==null) pick(1)
    }
    override fun onActivityResult(code:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(code,resultCode,data)
        if(resultCode!=RESULT_OK) return
        val uri=data?.data ?: return
        if(code==3) {
            val image=result ?: return
            job("正在保存",{
                check(contentResolver.openOutputStream(uri)?.use { image.compress(Bitmap.CompressFormat.PNG,100,it) }==true)
            }) { status.text="已保存 PNG" }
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
        status.text="请先选择人像和衣服"
        return false
    }
    private fun local(generate:Boolean) {
        if(!ready()) return
        val a=person!!; val b=shirt!!
        adjust.visibility=View.GONE
        useGan=generate
        result=null
        view.setImageBitmap(person)
        val startTime=android.os.SystemClock.elapsedRealtime()
        job(if(generate) "本机识别并生成衣缘，首次加载请稍候…" else "本机识别肩部和髋部…",{
            require(b.hasAlpha() && listOf(0,b.width-1).any { x-> Color.alpha(b.getPixel(x,0))<128 }) { "离线试穿需要透明背景的上衣 PNG" }
            val points=pose ?: landmarks(a)
            points to if(generate) fuse(applicationContext,a,b,points,fit,length) else dress(a,b,points,fit,length)
        }) {
            pose=it.first
            result=it.second
            view.setImageBitmap(result)
            adjust.visibility=View.VISIBLE
            status.text=if(generate) "本机耗时 ${android.os.SystemClock.elapsedRealtime()-startTime} ms · 光影适配及衣缘重绘完成" else "离线贴合预览 · 松开滑块更新，不模拟布料"
        }
    }
    private fun cloud() {
        if(!ready()) return
        val panel=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        fun field(label:String,value:String)=EditText(this).apply {
            hint=label
            setSingleLine()
            setText(value)
            isSaveEnabled=false
            panel.addView(this)
        }
        val address=field("完整 HTTPS 地址",prefs.getString("url", "https://api.openai.com/v1/images/edits")!!)
        val model=field("模型名称",prefs.getString("model","gpt-image-1")!!)
        val token=field("本次 API Key","").apply { inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }
        val dialog=AlertDialog.Builder(this).setTitle("双图编辑接口").setView(panel)
            .setMessage("只使用你信任的接口。密钥仅用于本次请求。")
            .setNegativeButton("取消",null).setPositiveButton("下一步",null).show()
        dialog.getButton(-1).setOnClickListener {
            val url=runCatching { endpoint(address.text.toString()) }.getOrNull()
            if(url==null) { address.error="需要 HTTPS 地址，以 /images/edits 结尾"; return@setOnClickListener }
            val name=model.text.toString().trim()
            val key=token.text.toString().trim()
            if(name.isEmpty() || key.isEmpty()) { token.error="请输入模型和密钥"; return@setOnClickListener }
            dialog.dismiss()
            AlertDialog.Builder(this).setTitle("确认发送并生成？")
                .setMessage("本次将向 $url 发送上方两张图片（含可见面部）、换装指令和密钥。模型 $name。服务商可能留存图片并收费。不会发送量体表。")
                .setNegativeButton("取消",null).setPositiveButton("发送一次"){ _,_->
                    prefs.edit().putString("url",url.toString()).putString("model",name).apply()
                    adjust.visibility=View.GONE
                    result=null
                    view.setImageBitmap(person)
                    job("生成中，请保持页面打开。退出不保证停止计费。",{
                        editor.render(url,key,name,person!!,shirt!!)
                    }) { result=it; view.setImageBitmap(it); status.text="AI 试衣效果仅供参考，不代表真实尺码" }
                }.show()
        }
    }
    override fun onDestroy() { super.onDestroy(); Thread { editor.stop() }.start() }
}
