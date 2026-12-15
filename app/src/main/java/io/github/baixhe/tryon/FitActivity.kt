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
        preview=Preview(this)
        root.addView(preview,LinearLayout.LayoutParams(MATCH_PARENT,0,1.35f))
        root.addView(row().apply {
            item("正面"){ preview.pose(0f) }
            item("侧面"){ preview.pose(90f) }
            item("背面"){ preview.pose(180f) }
            item("旧试衣"){ startActivity(Intent(this@FitActivity,MainActivity::class.java)) }
        })
        root.addView(row().apply {
            item("男模"){ switch(false) }
            item("女模"){ switch(true) }
            item("撤销"){ if(undo.isNotEmpty()) save(undo.removeLast(),false) }
            item("重置"){
                AlertDialog.Builder(this@FitActivity).setMessage("恢复当前档案的示例尺寸？")
                    .setPositiveButton("恢复"){ _,_->save(preset(female)) }.setNegativeButton("取消",null).show()
            }
        })
        list=row().apply { orientation=LinearLayout.VERTICAL }
        root.addView(ScrollView(this).apply { addView(list) },LinearLayout.LayoutParams(MATCH_PARENT,0,1f))
        setContentView(root)
        switch(prefs.getBoolean("female",false))
    }
    private fun switch(next:Boolean) {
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
        preview.update(values,female)
        list.removeAllViews()
        list.addView(TextView(this).apply { text="左右旋转 · 上下平移 · 双指缩放\n点击尺寸编辑，初始值为示例，左右对称" })
        for(field in measures) list.addView(button(field.label+"      "+fmt(values.getValue(field.key))+" cm  ›"){ edit(field) })
    }
    private fun edit(f:Measure) {
        val initial=values.getValue(f.key)
        val input=EditText(this).apply {
            inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(fmt(initial))
            selectAll()
        }
        val bar=SeekBar(this).apply {
            max=(f.max-f.min)*10
            progress=Math.round(initial*10).toInt()-f.min*10
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b:SeekBar,p:Int,user:Boolean) {
                    if(!user) return
                    val n=f.min+p/10.0
                    input.setText(fmt(n))
                    val trial=values+(f.key to n)
                    if(valid(trial)) preview.update(trial,female)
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
        val dialog=AlertDialog.Builder(this).setTitle(f.label+" · cm")
            .setMessage(f.guide+"\n可输入 "+f.min+"–"+f.max+" cm，保留一位小数")
            .setView(panel).setPositiveButton("保存",null).setNegativeButton("取消",null).create()
        dialog.setOnDismissListener { preview.update(values,female) }
        dialog.show()
        dialog.window?.setGravity(Gravity.BOTTOM)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val n=input.text.toString().replace(',','.').toDoubleOrNull()
            if(n==null || n !in f.min.toDouble()..f.max.toDouble()) {
                input.error="请检查输入范围"
            } else {
                val trial=values+(f.key to Math.round(n*10)/10.0)
                if(valid(trial)) {
                    save(trial)
                    dialog.dismiss()
                } else input.error="请核对身高、内侧腿长（身高的 33–55%）和臂长（24–43%）"
            }
        }
    }
    override fun onPause() { preview.onPause(); super.onPause() }
    override fun onResume() { super.onResume(); preview.onResume() }
}
