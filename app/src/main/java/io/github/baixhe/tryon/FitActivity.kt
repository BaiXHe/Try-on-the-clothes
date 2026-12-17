package io.github.baixhe.tryon

import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.ui.platform.ComposeView
import android.app.AlertDialog
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import kotlin.math.roundToInt


class FitActivity:ComponentActivity() {
    private lateinit var model:ModelView
    private val prefs by lazy { getSharedPreferences("model_dimensions_v1",0) }
    private lateinit var draft:Draft
    private lateinit var panel:ComposeView
    private lateinit var holder:ScrollView
    private var group=0
    private var index=0
    private val field get()=groups[group][index]
    private val back=object:OnBackPressedCallback(false){
        override fun handleOnBackPressed(){
            if(!draft.dirty)action(0)
            else AlertDialog.Builder(this@FitActivity).setMessage("放弃尚未保存的修改？")
                .setPositiveButton("放弃"){_,_->action(0)}.setNegativeButton("继续编辑",null).show()
        }
    }
    private fun refresh(){
        drawPanel(panel,panelInfo(draft,group,index))
        model.display(draft.values,field.key,draft.original)
    }
    private fun showEditor(show:Boolean){
        holder.visibility=if(show)View.VISIBLE else View.GONE
        back.isEnabled=show
        tabs.last().text=if(show)"收起" else "尺寸"
        if(show)refresh() else model.display(draft.values)
    }
    fun chooseGroup(g:Int){group=g;index=0;refresh()}
    fun chooseField(i:Int){index=i;refresh()}
    fun enter(){
        val f=field
        numberInput(f,draft.values.getValue(f.key)){n->
            val error=draft.change(f,n)
            if(error==null)refresh()
            error
        }
    }
    fun slide(value:Float){
        val f=field
        val range=draft.range(f)
        val n=range.first+((range.last-range.first)*value.coerceIn(0f,1f)).roundToInt()
        if(n/10.0==draft.values[f.key])return
        if(draft.change(f,n/10.0)==null)refresh()
    }
    fun action(i:Int){
        when(i){
            0->{draft.cancel();showEditor(false)}
            1->AlertDialog.Builder(this).setMessage("预览此版本的默认体型？保存后才会替换当前尺寸。")
                .setPositiveButton("恢复"){_,_->draft.restore();refresh()}.setNegativeButton("取消",null).show()
            2->{
                val ed=prefs.edit()
                for(f in measures)ed.putInt(f.key,(draft.values.getValue(f.key)*10).roundToInt())
                ed.apply()
                draft.commit()
                showEditor(false)
                Toast.makeText(this,"身体尺寸已保存到本机",Toast.LENGTH_SHORT).show()
            }
        }
    }
    private val tabs=mutableListOf<TextView>()
    private fun dp(n:Int)=(resources.displayMetrics.density*n).roundToInt()
    private val dark get()=resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK==Configuration.UI_MODE_NIGHT_YES
    private val paper get()=if(dark)0xff111113.toInt() else Color.WHITE
    private val ink get()=if(dark)Color.WHITE else 0xff151517.toInt()
    private fun capsule(color:Int)=GradientDrawable().apply{
        setCornerRadius(dp(30).toFloat())
        setColor(color)
    }
    private fun mark(index:Int){
        tabs.forEachIndexed { i,label->
            val selected=i==index
            label.isSelected=selected
            label.background=if(selected)capsule(ink) else null
            label.setTextColor(if(selected)paper else ink)
        }
    }
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        val defaults=try{
            assets.open("local-defaults.properties").use {profileDefaults(it)}
        }catch(_:java.io.IOException){preset()}
        val saved=readSaved(defaults){k,v->prefs.getInt(k,v)}
        draft=Draft(saved,defaults)
        if(state!=null){
            val values=state.getDoubleArray("draft")
            if(values!=null && values.size==measures.size)
                draft.resume(preset()+measures.mapIndexed{i,f->f.key to values[i]})
            group=state.getInt("group",0)
            index=state.getInt("index",0)
        }
        onBackPressedDispatcher.addCallback(this,back)
        val bg=if(dark)0xff1e1f21.toInt() else 0xffe8eaec.toInt()
        val safe=FrameLayout(this).apply{fitsSystemWindows=true;setBackgroundColor(bg)}
        val page=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
        val canvas=FrameLayout(this)
        val status=TextView(this).apply {
            text="正在加载模型…"
            gravity=Gravity.CENTER
            setTextColor(ink)
            textSize=15f
        }
        val tape=TapeOverlay(this,dark)
        model=ModelView(this,dark,tape,{mark(it)}) { loaded->
            if(loaded)status.visibility=View.GONE else {
                status.text="模型加载失败，点按重试"
                status.visibility=View.VISIBLE
                status.setOnClickListener {recreate()}
            }
        }
        model.display(draft.values)
        canvas.addView(model,FrameLayout.LayoutParams(-1,-1))
        canvas.addView(tape,FrameLayout.LayoutParams(-1,-1))
        canvas.addView(status,FrameLayout.LayoutParams(-1,-1))
        page.addView(canvas,LinearLayout.LayoutParams(-1,0,1f))
        val bar=LinearLayout(this).apply{
            setGravity(Gravity.CENTER)
            background=capsule(paper)
            setPadding(dp(4),dp(4),dp(4),dp(4))
        }
        listOf("正面","侧面","背面","上身","尺寸").forEachIndexed { index,name->
            val tab=TextView(this).apply{
                gravity=Gravity.CENTER
                text=name
                textSize=15f
                typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
                isFocusable=true
                setOnClickListener {
                    if(index!=4)model.showAngle(index)
                    else if(back.isEnabled)back.handleOnBackPressed() else showEditor(true)
                }
            }
            bar.addView(tab,LinearLayout.LayoutParams(0,dp(48),1f))
            tabs.add(tab)
        }
        mark(model.selected)
        page.addView(bar,LinearLayout.LayoutParams(minOf(dp(354),resources.displayMetrics.widthPixels-dp(28)).coerceAtLeast(dp(160)),-2).apply{
            gravity=Gravity.CENTER_HORIZONTAL
            bottomMargin=dp(14)
        })
        holder=ScrollView(this).apply{setBackgroundColor(paper)}
        panel=ComposeView(this)
        holder.addView(panel,FrameLayout.LayoutParams(-1,-2))
        val wide=resources.configuration.orientation==Configuration.ORIENTATION_LANDSCAPE
        val all=LinearLayout(this).apply{orientation=if(wide)LinearLayout.HORIZONTAL else LinearLayout.VERTICAL}
        all.addView(page,if(wide)LinearLayout.LayoutParams(0,-1,1f) else LinearLayout.LayoutParams(-1,0,1f))
        all.addView(holder,if(wide)LinearLayout.LayoutParams(minOf(dp(410),resources.displayMetrics.widthPixels/2),-1)
            else LinearLayout.LayoutParams(-1,minOf(dp(369),resources.displayMetrics.heightPixels/2)))
        safe.addView(all,FrameLayout.LayoutParams(-1,-1))
        showEditor(state?.getBoolean("editing",false)==true)
        model.restore(state)
        mark(model.selected)
        setContentView(safe)
    }
    override fun onSaveInstanceState(state:Bundle){model.save(state)
        state.putBoolean("editing",back.isEnabled)
        state.putInt("group",group);state.putInt("index",index)
        state.putDoubleArray("draft",measures.map{draft.values.getValue(it.key)}.toDoubleArray())
        super.onSaveInstanceState(state)}
    override fun onPause(){model.active=false;super.onPause()}
    override fun onResume(){super.onResume();model.active=true}
}
