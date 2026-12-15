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

class FitActivity:Activity() {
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
    private var category=0
    private var currentGroup=-1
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
    private var female=false
    private lateinit var preview:Preview
    private lateinit var title:TextView
    private lateinit var list:LinearLayout
    private var values=preset(false).toMutableMap()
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
    private fun LinearLayout.item(label:String,action:()->Unit) {
        addView(button(label,action),LinearLayout.LayoutParams(0,WRAP_CONTENT,1f))
    }
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        val root=row().apply { orientation=LinearLayout.VERTICAL }
        root.setOnApplyWindowInsetsListener { v,i ->
            v.setPadding(i.systemWindowInsetLeft+dp(10),i.systemWindowInsetTop,
                i.systemWindowInsetRight+dp(10),i.systemWindowInsetBottom)
            i
        }
        title=TextView(this).apply { textSize=17f; gravity=Gravity.CENTER }
        root.addView(title,MATCH_PARENT,dp(36))
        preview=Preview(this).apply { id=android.R.id.custom }
        photo=ImageView(this).apply {
            visibility=android.view.View.GONE
            scaleType=ImageView.ScaleType.FIT_CENTER
            setOnTouchListener { _,e ->
                if(e.actionMasked==android.view.MotionEvent.ACTION_UP) calibrate(e.x)
                true
            }
        }
        root.addView(row().apply {
            addView(preview,LinearLayout.LayoutParams(0,MATCH_PARENT,1f))
            addView(photo,LinearLayout.LayoutParams(0,MATCH_PARENT,1f))
        },LinearLayout.LayoutParams(MATCH_PARENT,0,1.55f))
        root.addView(row().apply {
            item("正面"){ preview.pose(0f) }
            item("侧面"){ preview.pose(90f) }
            item("背面"){ preview.pose(180f) }
            item("脸部"){ preview.portrait() }
            item("材质"){ preview.clay=!preview.clay; preview.requestRender() }
            item("AI 试衣"){
                AlertDialog.Builder(this@FitActivity).setTitle("选择试衣人像")
                    .setItems(arrayOf("我的 3D 数字人（正面）","从相册选真人照片")) { _,which->
                        if(which==0) {
                            preview.capture { bitmap->
                                if(bitmap==null) toast("截图失败，请重新尝试")
                                else {
                                    TryActivity.avatar=bitmap
                                    startActivity(Intent(this@FitActivity,TryActivity::class.java).putExtra("avatar",true))
                                }
                            }
                        } else startActivity(Intent(this@FitActivity,TryActivity::class.java))
                    }.show()
            }
        })
        root.addView(row().apply {
            item("男模"){ switch(false) }
            item("女模"){ switch(true) }
            item("布料"){ clothMenu() }
            item("吹风"){ if(fabric==null) clothMenu() else preview.wind() }
            item("撤销"){ if(undo.isNotEmpty()) save(undo.removeLast(),false) }
            item("重置"){
                AlertDialog.Builder(this@FitActivity).setMessage("恢复当前档案的示例尺寸？")
                    .setPositiveButton("恢复"){ _,_->save(preset(female)) }.setNegativeButton("取消",null).show()
            }
        })
        root.addView(row().apply {
            item("量体"){ category=0; photo.visibility=android.view.View.GONE; preview.pose(0f); refresh() }
            item("体态"){ category=1; photo.visibility=android.view.View.GONE; preview.pose(90f); refresh() }
            item("捏脸"){ category=2; if(photo.drawable!=null) photo.visibility=android.view.View.VISIBLE; preview.portrait(); refresh() }
            item("照片开关"){ choosePhoto() }
        })
        list=row().apply { orientation=LinearLayout.VERTICAL }
        root.addView(ScrollView(this).apply { addView(list) },LinearLayout.LayoutParams(MATCH_PARENT,0,1f))
        setContentView(root)
        switch(prefs.getBoolean("female",false))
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
        title.text=(if(female) "女模" else "男模")+"  ·  "+fmt(values.getValue("height"))+" cm   /   本地档案"
        preview.update(values,female,scan)
        list.removeAllViews()
        val group=when(category) {
            1 -> appearance.take(4)
            2 -> appearance.drop(4)
            else -> measures
        }
        list.addView(TextView(this).apply {
            text=when(category) {
                1 -> "体态 · 调节轮廓及重心，数值仅用于外观"
                2 -> if(scan!=null) "面部网格已启用 · 再点照片开关清除，恢复手动五官" else "捏脸 · 单人正面照仅本次使用，识别失败可手动调整"
                else -> "量体 · 滑动旋转或平移，双指缩放。初始值为示例"
            }
        })
        for(field in group) list.addView(button(field.label+"      "+fmt(values.getValue(field.key))+unit(field)+"  ›"){ edit(field) })
        if(currentGroup!=category) {
            currentGroup=category
            (list.parent as? ScrollView)?.scrollTo(0,0)
        }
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
    override fun onResume() { super.onResume(); preview.onResume() }
}
