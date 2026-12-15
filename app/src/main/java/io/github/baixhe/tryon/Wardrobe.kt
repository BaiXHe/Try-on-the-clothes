package io.github.baixhe.tryon

import android.app.*
import android.graphics.*
import android.widget.*
import android.text.InputType
import java.io.File
import java.util.UUID

fun advice(chest:Double,garment:Double):String {
    if(garment<=0.0) return "填写成衣整圈胸围可比较胸部余量"
    val gap=Math.round((garment-chest)*10)/10.0
    val fit=when {
        gap<0 -> "小于身体胸围，非弹力面料可能偏紧"
        gap<5 -> "余量较少，注意活动空间"
        gap<14 -> "常规宽松度，可单穿"
        else -> "宽松轮廓，可尝试叠穿"
    }
    return "胸围差 $gap cm · $fit。未计面料弹性及肩宽。"
}
class Wardrobe(private val activity:Activity) {
    private val dir=File(activity.filesDir,"wardrobe").apply { mkdirs() }
    private val prefs=activity.getSharedPreferences("clothes",0)
    private fun name(id:String)=prefs.getString(id,"上衣") ?: "上衣"
    private fun guide(id:String):String {
        val body=activity.getSharedPreferences("body_v1",0)
        val f=body.getBoolean("female",false)
        val chest=body.getInt("$f.chest",if(f) 880 else 960)/10.0
        val width=prefs.getInt("$id.width",0)/10.0
        val cut=advice(chest,width)
        val style=if(width>chest+14) "休闲 · 直筒牛仔裤 + 帆布鞋，保持下半身线条利落"
            else "简约 · 高腰长裤 + 低帮鞋，外搭短夹克"
        val color=if(prefs.getBoolean("$id.dark",false)) "明暗对比 · 米白下装和浅色鞋" else "明暗对比 · 炭灰下装和深色包"
        return "当前档案胸围 $chest cm\n$cut\n\n穿搭模板\n$style\n$color"
    }
    fun add(bitmap:Bitmap) {
        val panel=LinearLayout(activity).apply { orientation=LinearLayout.VERTICAL }
        val label=EditText(activity).apply { hint="上衣名称（例如黑色短袖）" }
        val size=EditText(activity).apply {
            hint="成衣胸围 cm（平铺胸宽 × 2，选填）"
            inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        panel.addView(label)
        panel.addView(size)
        val dialog=AlertDialog.Builder(activity).setTitle("只保存服装图片和尺寸到本机")
            .setView(panel).setPositiveButton("保存",null).setNegativeButton("取消",null).show()
        dialog.getButton(-1).setOnClickListener {
            val width=if(size.text.isBlank()) 0.0 else size.text.toString().replace(',','.').toDoubleOrNull()
            if(width==null || width !in 0.0..350.0) { size.error="请输入有效厘米数"; return@setOnClickListener }
            val id=UUID.randomUUID().toString()
            val title=label.text.toString().trim().take(48).ifBlank { "上衣" }
            dialog.dismiss()
            Thread {
                val file=File(dir,id)
                val saved=runCatching {
                    var sum=0.0
                    var count=0
                    for(y in 0 until bitmap.height step 10) for(x in 0 until bitmap.width step 10) {
                        val c=bitmap.getPixel(x,y)
                        if(Color.alpha(c)<128) continue
                        sum+=Color.red(c)*.3+Color.green(c)*.59+Color.blue(c)*.11
                        count++
                    }
                    file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
                    check(prefs.edit().putString(id,title).putInt("$id.width",Math.round(width*10).toInt())
                        .putBoolean("$id.dark",sum<128*count).commit())
                }.isSuccess
                if(!saved) file.delete()
                activity.runOnUiThread {
                    if(!activity.isDestroyed && !activity.isFinishing) {
                        if(saved) AlertDialog.Builder(activity).setTitle(title).setMessage(guide(id)).setPositiveButton("完成",null).show()
                        else Toast.makeText(activity,"保存失败，请检查存储空间",Toast.LENGTH_LONG).show()
                    }
                }
            }.start()
        }
    }
    fun open(selected:(Bitmap)->Unit) {
        val files=dir.listFiles()?.filter { prefs.contains(it.name) }?.sortedByDescending { it.lastModified() }.orEmpty()
        if(files.isEmpty()) { Toast.makeText(activity,"先选衣服，再点存入衣橱",Toast.LENGTH_SHORT).show(); return }
        AlertDialog.Builder(activity).setTitle("我的衣橱 · 点击查看建议")
            .setItems(files.map { name(it.name) }.toTypedArray()){ _,index->
                val file=files[index]
                val id=file.name
                val thumb=ImageView(activity).apply {
                    setImageBitmap(BitmapFactory.decodeFile(file.path,BitmapFactory.Options().apply { inSampleSize=4 }))
                    adjustViewBounds=true
                    maxHeight=(activity.resources.displayMetrics.heightPixels*.18).toInt()
                }
                AlertDialog.Builder(activity).setTitle(name(id)).setView(thumb).setMessage(guide(id))
                    .setPositiveButton("试穿"){ _,_->
                        BitmapFactory.decodeFile(file.path)?.let(selected)
                    }.setNegativeButton("关闭",null).setNeutralButton("删除"){ _,_->
                        AlertDialog.Builder(activity).setMessage("删除这件衣服的本机副本？")
                            .setPositiveButton("删除"){ _,_->
                                if(file.delete()) prefs.edit().remove(id).remove("$id.width").remove("$id.dark").apply()
                            }.setNegativeButton("取消",null).show()
                    }.show()
            }.show()
    }
}
