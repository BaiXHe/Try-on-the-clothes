package io.github.baixhe.tryon

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.*
import android.widget.*
import java.util.Locale

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import top.yukonga.miuix.kmp.basic.Button as MButton
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text

class FitActivity:ComponentActivity() {
    private var cut=Cut.TEE
    private var fabric:Fabric?=null
    private var ease=2.4
    private var pattern:android.graphics.Bitmap?=null
    private fun clothMenu() {
        val box=row().apply { orientation=LinearLayout.VERTICAL }
        val shapes=Spinner(this).apply {
            adapter=ArrayAdapter(this@FitActivity,android.R.layout.simple_spinner_dropdown_item,Cut.values().map { it.label })
            setSelection(cut.ordinal)
        }
        box.addView(shapes)
        box.addView(button("从透明上衣照片估算版型"){
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),43)
            shapeTarget=shapes
        })
        val options=RadioGroup(this)
        val labels=listOf("不穿外层")+Fabric.values().map { it.label }
        labels.forEachIndexed { index,label->
            options.addView(RadioButton(this).apply {
                id=100+index
                text=label
            })
        }
        options.check(101+(fabric?.ordinal ?: 1))
        box.addView(options)
        val value=TextView(this)
        fun label(n:Int) { value.text="衣摆初始余量 "+fmt(n/10.0)+" cm（径向）" }
        val slider=SeekBar(this).apply {
            max=55
            progress=(ease*10).toInt()
            label(progress)
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b:SeekBar,p:Int,user:Boolean) { label(p) }
                override fun onStartTrackingTouch(b:SeekBar) {}
                override fun onStopTrackingTouch(b:SeekBar) {}
            })
        }
        box.addView(value)
        box.addView(slider)
        val useTexture=CheckBox(this).apply {
            text="使用已选面料图案"
            isEnabled=pattern!=null
            isChecked=pattern!=null
        }
        box.addView(useTexture)
        fun applySelection() {
            cut=Cut.values()[shapes.selectedItemPosition]
            fabric=Fabric.values().getOrNull(options.checkedRadioButtonId-101)
            ease=slider.progress/10.0
            if(!useTexture.isChecked) pattern=null
            preview.wear(fabric,ease,pattern,cut)
            preview.pose(0f)
        }
        AlertDialog.Builder(this).setTitle("3D 上衣")
            .setMessage("选择面料与宽松度。上身后点吹风观察布料回落。")
            .setView(ScrollView(this).apply { addView(box) }).setPositiveButton("应用"){ _,_->applySelection() }
            .setNegativeButton("取消",null)
            .setNeutralButton("面料图片"){ _,_->
                applySelection()
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),42)
            }.show()
    }
    private var shapeTarget:Spinner?=null
    private fun suggestShape(uri:android.net.Uri) {
        val target=shapeTarget ?: return
        shapeTarget=null
        Thread {
            val guess=runCatching {
                val src=android.graphics.ImageDecoder.createSource(contentResolver,uri)
                val bm=android.graphics.ImageDecoder.decodeBitmap(src) { dec,info,_->
                    dec.allocator=android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                    dec.setTargetSampleSize(maxOf(1,maxOf(info.size.width,info.size.height)/400))
                }
                val px=IntArray(bm.width*bm.height)
                bm.getPixels(px,0,bm.width,0,0,bm.width,bm.height)
                require(px.any { it ushr 24<64 })
                inferCut(px,bm.width,bm.height)
            }.getOrNull()
            runOnUiThread {
                if(!target.isAttachedToWindow) return@runOnUiThread
                if(guess==null) toast("请用透明背景的正面上衣平铺图")
                else {
                    target.setSelection(guess.ordinal)
                    toast("估算为"+guess.label+"，可手动修改后应用")
                }
            }
        }.start()
    }
    private fun importPattern(uri:android.net.Uri) {
        Thread {
            val image=runCatching {
                val source=android.graphics.ImageDecoder.createSource(contentResolver,uri)
                android.graphics.ImageDecoder.decodeBitmap(source) { decoder,_,_->
                    decoder.setTargetSize(512,512)
                    decoder.allocator=android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                }
            }.getOrNull()
            runOnUiThread {
                if(isDestroyed || isFinishing) return@runOnUiThread
                if(image==null) { toast("无法读取图案"); return@runOnUiThread }
                pattern=image
                if(fabric==null) fabric=Fabric.COTTON
                preview.wear(fabric,ease,pattern,cut)
            }
        }.start()
    }
    private lateinit var photo:ImageView
    private var scan:Scan?=null
    private var ratio:Double?=null
    private var left:Float?=null
    private var category by mutableIntStateOf(0)
    private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_LONG).show()
    private fun choosePhoto() {
        if(photo.drawable!=null) {
            clearPhoto()
            refresh()
            return
        }
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),23)
    }
    private fun clearPhoto() {
        scan=null
        photo.setImageDrawable(null)
        photo.visibility=android.view.View.GONE
        left=null
        ratio=null
    }
    override fun onActivityResult(code:Int,result:Int,data:Intent?) {
        super.onActivityResult(code,result,data)
        if(code==43 && result==RESULT_OK) { data?.data?.let { suggestShape(it) }; return }
        if(code==42 && result==RESULT_OK) { data?.data?.let { importPattern(it) }; return }
        if(code!=23 || result!=RESULT_OK) return
        val uri=data?.data ?: return
        val profile=female
        Thread {
            val ref=runCatching { reference(contentResolver,uri) }.getOrNull()
            val fitted=ref?.let { runCatching { reconstruct(it.image) }.getOrNull() }
            runOnUiThread {
                if(isDestroyed || isFinishing || profile!=female) return@runOnUiThread
                if(ref==null) { toast("无法读取照片"); return@runOnUiThread }
                scan=fitted
                category=2
                photo.setImageBitmap(ref.image)
                photo.visibility=android.view.View.VISIBLE
                ratio=ref.fraction
                left=null
                preview.portrait()
                refresh()
                toast(if(fitted!=null) "面部网格已生成，当前照片只在本次会话使用" else if(ratio==null) "未定位到单人双眼，可对照照片手动调整" else "依次点照片中左右太阳穴外缘，避开发丝")
            }
        }.start()
    }
    private fun calibrate(x:Float) {
        val fraction=ratio ?: return
        val drawable=photo.drawable ?: return
        val bounds=android.graphics.RectF(drawable.bounds)
        photo.imageMatrix.mapRect(bounds)
        if(x !in bounds.left..bounds.right || bounds.width()<=0) return
        val start=left
        if(start==null) {
            left=x
            toast("再点另一侧头部外缘")
            return
        }
        left=null
        val width=kotlin.math.abs(x-start)/bounds.width()
        val skull=section(0.0,values.getValue("head"),1.19)
        val estimate=Math.round(10*fraction*2*skull.a/width)/10.0
        if(estimate !in 4.0..8.0) { toast("结果超出范围，请重新点选两侧边缘"); return }
        AlertDialog.Builder(this).setTitle("估算瞳距 "+fmt(estimate)+" cm")
            .setMessage("依据照片双眼间距、点选宽度及当前头围近似换算。仅供外观参考。")
            .setPositiveButton("应用"){ _,_->save(values+("eyes" to estimate)) }
            .setNegativeButton("取消",null).show()
    }
    private val prefs by lazy { getSharedPreferences("body_v1",MODE_PRIVATE) }
    private var female by mutableStateOf(false)
    private lateinit var preview:Preview
    private var values by mutableStateOf(preset(false).toMutableMap())
    private val undo=ArrayDeque<Map<String,Double>>()
    private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
    private fun fmt(n:Double)=String.format(Locale.ROOT,"%.1f",n)
    private fun row()=LinearLayout(this)
    private fun button(label:String,action:()->Unit)=Button(this).apply {
        text=label
        textSize=14f
        setPadding(0,0,0,0)
        setOnClickListener { action() }
    }
    private var tab by mutableIntStateOf(0)
    private var facing by mutableIntStateOf(0)
    private var revision by mutableIntStateOf(0)
    private fun tryOn(useAvatar:Boolean,garment:android.graphics.Bitmap?=null) {
        fun open(bm:android.graphics.Bitmap?) {
            TryActivity.avatar=bm
            TryActivity.anchors=bm?.let { frame->
                val cm=values.getValue("height").toFloat()
                val scale=frame.height/(cm*maxOf(1.09f,.64f*preview.height/preview.width.coerceAtLeast(1)))
                val hip=values.getValue("inside").toFloat()
                val shoulder=values.getValue("shoulder").toFloat()
                val breadth=values.getValue("hip").toFloat()*.30f
                fun pair(y:Float,span:Float)=listOf(-1,1).map { dir->
                    XY(frame.width/2f+dir*span*scale/2,frame.height/2f+(cm/2-y)*scale)
                }
                pair(cm*.818f,shoulder)+pair(hip+(cm*.818f-hip)*.15f,breadth)
            }
            TryActivity.garment=garment
            startActivity(Intent(this,TryActivity::class.java))
        }
        if(!useAvatar) open(null) else preview.capture {
            if(it!=null) open(it) else toast("截图失败，请稍后重试")
        }
    }
    private fun resetProfile() {
        AlertDialog.Builder(this).setMessage("恢复当前档案的示例尺寸？")
            .setPositiveButton("恢复"){ _,_->save(preset(female)) }.setNegativeButton("取消",null).show()
    }
    override fun onCreate(state:Bundle?) {
        applyLite()
        super.onCreate(state)
        tab=state?.getInt("tab") ?: 0
        preview=Preview(this).apply { id=android.R.id.custom; dark=darkUi() }
        photo=ImageView(this).apply {
            visibility=android.view.View.GONE
            scaleType=ImageView.ScaleType.FIT_CENTER
            setOnTouchListener { _,e->
                if(e.actionMasked==android.view.MotionEvent.ACTION_UP) calibrate(e.x)
                true
            }
        }
        switch(prefs.getBoolean("female",false))
        setContent {
            Lite {
                BackHandler(tab!=0) { tab=0; photo.visibility=android.view.View.GONE; preview.pose(0f); facing=0 }
                val pages=listOf("试衣间","衣橱","我的")
                Heading(pages[tab],if(tab==0) "TRY ON THE CLOTHES" else if(tab==1) "本地收藏" else "个人档案",
                    if(tab==2) "外观" else "离线轻量") { themeDialog() }
                if(tab==1) {
                    key(revision) { Closet(Modifier.weight(1f)) }
                } else {
                    val current=revision
                    val short=androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp<510
                    if(!short || tab==0) {
                        AndroidView(factory={ ctx->
                            LinearLayout(ctx).apply {
                                for(child in listOf(preview,photo)) {
                                    (child.parent as? android.view.ViewGroup)?.removeView(child)
                                    addView(child,LinearLayout.LayoutParams(0,MATCH_PARENT,1f))
                                }
                            }
                        },modifier=Modifier.fillMaxWidth().weight(if(tab==0) 1f else .86f))
                    }
                    if(tab==0) {
                        if(!short) {
                            Group(listOf("正面","侧面","背面","近景"),facing) { n->
                                facing=n
                                if(n==3) preview.portrait() else preview.pose(90f*n)
                            }
                            Card(Modifier.fillMaxWidth(),insideMargin=androidx.compose.ui.unit.DpSize(16.dp,12.dp)) {
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                                    for(k in listOf("height","chest","waist","hip")) {
                                        Column {
                                            Note(measures.first { it.key==k }.label)
                                            Text(fmt(values.getValue(k)),fontSize=19.sp,fontWeight=FontWeight.Medium)
                                        }
                                    }
                                }
                            }
                        }
                        Group(listOf("选面料","吹风","切换材质","选照片")) { n->
                            when(n) {
                                0->clothMenu()
                                1->if(fabric==null) clothMenu() else preview.wind()
                                2->{ preview.clay=!preview.clay; preview.requestRender() }
                                else->tryOn(false)
                            }
                        }
                        MButton("用数字人试衣",onClick={tryOn(true)},modifier=Modifier.fillMaxWidth(),submit=true,cornerRadius=26.dp)
                    } else {
                        Group(listOf("量体","体态","捏脸"),category) { n->
                            category=n
                            photo.visibility=if(n==2 && photo.drawable!=null) android.view.View.VISIBLE else android.view.View.GONE
                            if(n==2) preview.portrait() else preview.pose(n*90f)
                            refresh()
                        }
                        key(current) { Profile(Modifier.weight(1f)) }
                    }
                }
                Card(Modifier.fillMaxWidth(),insideMargin=androidx.compose.ui.unit.DpSize(5.dp,5.dp),cornerRadius=30.dp) {
                    Row(Modifier.fillMaxWidth()) {
                        for(i in pages.indices) Pill(pages[i],i==tab,Modifier.weight(1f)) {
                            tab=i
                            photo.visibility=if(i==2 && category==2 && photo.drawable!=null) android.view.View.VISIBLE else android.view.View.GONE
                            facing=0
                            if(i==2 && category==2) preview.portrait() else preview.pose(0f)
                        }
                    }
                }
            }
        }
    }
    override fun onSaveInstanceState(out:Bundle) {
        out.putInt("tab",tab)
        super.onSaveInstanceState(out)
    }
    private fun themeDialog() {
        val cfg=getSharedPreferences("lite",0)
        AlertDialog.Builder(this).setTitle("外观").setSingleChoiceItems(arrayOf("跟随系统","纯白","素黑"),cfg.getInt("mode",0)) { dialog,i->
            dialog.dismiss()
            if(i!=cfg.getInt("mode",0)) { cfg.edit().putInt("mode",i).apply(); recreate() }
        }.show()
    }
    @Composable private fun Profile(modifier:Modifier) {
        val group=when(category) { 1->appearance.take(4); 2->appearance.drop(4); else->measures }
        LazyColumn(modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            item { Group(listOf("男模","女模","撤销","重置"),if(female) 1 else 0) { i->
                when(i) {
                    0,1->if((i==1)!=female) switch(i==1)
                    2->if(undo.isNotEmpty()) save(undo.removeLast(),false) else toast("没有可撤销的修改")
                    else->resetProfile()
                }
            } }
            if(category==2) item {
                MButton(if(photo.drawable==null) "导入正面照" else "清除参考照片",onClick={choosePhoto()},modifier=Modifier.fillMaxWidth())
            }
            item { Note(when(category) {
                1->"外观参数仅用于调整体态。"
                2->if(scan!=null) "已应用面部网格，清除照片后可手动调整。" else "照片仅在本次会话使用。"
                else->"单位 cm · 初始数据为示例，点选查看量法并修改。"
            }) }
            items(group.size) { i->
                val field=group[i]
                Card(Modifier.fillMaxWidth().clickable { edit(field) },insideMargin=androidx.compose.ui.unit.DpSize(16.dp,15.dp)) {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                        Text(field.label,fontSize=16.sp)
                        Text(fmt(values.getValue(field.key))+unit(field)+"   ›",fontSize=16.sp)
                    }
                }
            }
        }
    }
    @Composable private fun Closet(modifier:Modifier) {
        val files=java.io.File(filesDir,"wardrobe").listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
        val clothes=getSharedPreferences("clothes",0)
        Column(modifier,verticalArrangement=Arrangement.spacedBy(12.dp)) {
            MButton("添加上衣",onClick={startActivity(Intent(this@FitActivity,TryActivity::class.java).putExtra("add",true))},modifier=Modifier.fillMaxWidth(),submit=true)
            if(files.isEmpty()) {
                Box(Modifier.fillMaxWidth().weight(1f),contentAlignment=Alignment.Center) {
                    Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        Text("衣橱还空着",fontSize=21.sp,fontWeight=FontWeight.Medium)
                        Note("选一张上衣平铺图，去底后存入衣橱。")
                    }
                }
            } else {
                Note("点击服装试穿，或在管理中查看尺码建议。")
                androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                    columns=androidx.compose.foundation.lazy.grid.GridCells.Fixed(2),
                    modifier=Modifier.weight(1f),
                    horizontalArrangement=Arrangement.spacedBy(10.dp),
                    verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    items(files.size) { i->
                        val file=files[i]
                        val thumb=remember(file.path) {
                            android.graphics.BitmapFactory.decodeFile(file.path,android.graphics.BitmapFactory.Options().apply { inSampleSize=4 })
                        }
                        Card(Modifier.fillMaxWidth().clickable {
                            tryOn(false,android.graphics.BitmapFactory.decodeFile(file.path))
                        },insideMargin=androidx.compose.ui.unit.DpSize(12.dp,12.dp)) {
                            if(thumb!=null) Image(thumb.asImageBitmap(),null,Modifier.fillMaxWidth().aspectRatio(1f))
                            Text(clothes.getString(file.name,null) ?: "上衣",fontSize=16.sp,maxLines=1)
                        }
                    }
                }
                MButton("管理衣橱与搭配建议",onClick={Wardrobe(this@FitActivity).open { tryOn(false,it) }},modifier=Modifier.fillMaxWidth())
            }
        }
    }
    private fun switch(next:Boolean) {
        clearPhoto()
        female=next
        prefs.edit().putBoolean("female",next).apply()
        undo.clear()
        val loaded=preset(next).mapValues { (k,v) -> prefs.getInt("$next.$k",(v*10).toInt())/10.0 }
        values=(if(valid(loaded)) loaded else preset(next)).toMutableMap()
        refresh()
    }
    private fun save(m:Map<String,Double>,remember:Boolean=true) {
        if(remember) {
            if(undo.size>=30) undo.removeFirst()
            undo.addLast(values.toMap())
        }
        values=m.toMutableMap()
        val edit=prefs.edit()
        for((k,v) in values) edit.putInt("$female.$k",Math.round(v*10).toInt())
        edit.apply()
        refresh()
    }
    private fun refresh() {
        revision++
        preview.update(values,female,scan)
    }
    private fun unit(f:Measure)=when(f.key) {
        "lean" -> "°"
        "hair" -> ""
        "eyes","mouth" -> " cm"
        else -> if(f in measures) " cm" else " %"
    }
    private fun edit(f:Measure) {
        val initial=values.getValue(f.key)
        val step=if(f.key=="hair") 1 else 10
        val input=EditText(this).apply {
            inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
            setText(fmt(initial))
            selectAll()
        }
        val bar=SeekBar(this).apply {
            max=(f.max-f.min)*step
            progress=Math.round(initial*step).toInt()-f.min*step
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b:SeekBar,p:Int,user:Boolean) {
                    if(!user) return
                    val n=f.min+p/step.toDouble()
                    input.setText(fmt(n))
                    val trial=values+(f.key to n)
                    if(valid(trial)) preview.update(trial,female,scan)
                }
                override fun onStartTrackingTouch(b:SeekBar) {}
                override fun onStopTrackingTouch(b:SeekBar) {}
            })
        }
        val panel=row().apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(20),dp(10),dp(20),0)
            addView(input)
            addView(bar)
        }
        val dialog=AlertDialog.Builder(this).setTitle(f.label+unit(f))
            .setMessage(f.guide+"\n可输入 "+f.min+"–"+f.max+unit(f))
            .setView(panel).setPositiveButton("保存",null).setNegativeButton("取消",null).create()
        dialog.setOnDismissListener { preview.update(values,female,scan) }
        dialog.show()
        dialog.window?.setGravity(Gravity.BOTTOM)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val n=input.text.toString().replace(',','.').toDoubleOrNull()
            if(n==null || n !in f.min.toDouble()..f.max.toDouble()) {
                input.error="请检查输入范围"
            } else {
                val trial=values+(f.key to Math.round(n*step)/step.toDouble())
                if(valid(trial)) {
                    save(trial)
                    dialog.dismiss()
                } else input.error="请核对厚度（0 或围度的 14–41%）、腿长（身高的 33–55%）和臂长（24–43%）"
            }
        }
    }
    override fun onPause() { preview.onPause(); super.onPause() }
    override fun onResume() { super.onResume(); preview.onResume(); revision++ }
}
