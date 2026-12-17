package io.github.baixhe.tryon

import android.app.AlertDialog
import android.text.InputType
import android.widget.EditText
import android.view.WindowManager
import kotlin.math.roundToInt

internal data class PanelInfo(val group:Int,val index:Int,val fields:List<String>,
    val value:String,val caption:String,val guide:String,val fraction:Float)

internal fun FitActivity.numberInput(f:Measure,v:Double,submit:(Double)->String?){
    val input=EditText(this).apply{
        inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        setSingleLine()
        setText(fmt(v))
        selectAll()
    }
    val dialog=AlertDialog.Builder(this).setTitle(f.label+"（cm）").setMessage(f.guide)
        .setView(input).setPositiveButton("预览",null).setNegativeButton("取消",null).create()
    dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
    dialog.show()
    input.requestFocus()
    dialog.getButton(-1).setOnClickListener {
        val n=input.text.toString().trim().replace(',','.').toDoubleOrNull()
        if(n==null)input.error="请输入数字"
        else {
            val reason=submit(n)
            if(reason==null)dialog.dismiss() else input.error=reason
        }
    }
}

internal fun panelInfo(d:Draft,g:Int,i:Int):PanelInfo{
    val f=groups[g][i]
    val r=d.range(f)
    val v=d.values.getValue(f.key)
    val before=d.original.getValue(f.key)
    val fraction=if(v==0.0)0f else ((v*10-r.first)/(r.last-r.first).coerceAtLeast(1)).toFloat().coerceIn(0f,1f)
    fun reading(x:Double)=if(x==0.0)"自动" else fmt(x)
    val caption=f.label+if(before==v)"  ·  厘米" else "  ·  "+reading(before)+" → "+reading(v)
    val estimated=f in depths && v>0 && v==d.defaults[f.key] && d.defaults!=preset()
    val guide=if(estimated)"预设厚度为估算值。"+f.guide else f.guide
    return PanelInfo(g,i,groups[g].map{it.label},if(v==0.0)"自动" else fmt(v)+" cm",caption,guide,fraction)
}
