package io.github.baixhe.tryon

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.*

/** Transparent, non-interactive sibling of the Filament TextureView. */
internal class TapeOverlay(ctx:Context,private val dark:Boolean):View(ctx){
    private val dp=resources.displayMetrics.density
    private val textSizePx=12f*resources.displayMetrics.scaledDensity
    private val blue=if(dark)0xff54adff.toInt() else 0xff0968e9.toInt()
    private val white=0xfffafcff.toInt()
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap=Paint.Cap.ROUND
        strokeJoin=Paint.Join.ROUND
        textSize=textSizePx
    }
    private val dash=DashPathEffect(floatArrayOf(3.2f*dp,3.2f*dp),0f)
    private val near=Path()
    private val far=Path()
    private var guide:TapeGuide?=null
    private var camera:Projection?=null
    private var started=0L
    private var pulse=0f
    fun show(next:TapeGuide?,projection:Projection?=null){
        if(next==null && guide==null)return
        if(next?.key!=guide?.key)started=if(next!=null && android.animation.ValueAnimator.areAnimatorsEnabled())
            android.os.SystemClock.uptimeMillis() else 0L
        guide=next;camera=projection
        invalidate()
    }
    private fun solid(c:Canvas,path:Path){
        paint.style=Paint.Style.STROKE
        paint.pathEffect=null
        paint.color=0xbfffffff.toInt();paint.strokeWidth=(3.8f+pulse)*dp
        c.drawPath(path,paint)
        paint.color=blue;paint.strokeWidth=(2.25f+pulse)*dp
        c.drawPath(path,paint)
    }
    private fun dashed(c:Canvas,path:Path){
        paint.style=Paint.Style.STROKE
        paint.pathEffect=dash
        paint.color=blue;paint.alpha=185;paint.strokeWidth=1.35f*dp
        c.drawPath(path,paint)
        paint.pathEffect=null
    }
    private fun dot(c:Canvas,x:Float,y:Float){
        paint.style=Paint.Style.FILL
        paint.color=white;c.drawCircle(x,y,(4.6f+pulse)*dp,paint)
        paint.color=blue;c.drawCircle(x,y,(3.25f+pulse)*dp,paint)
    }
    private fun loop(c:Canvas,points:List<Anchor>,q:Projection){
        near.rewind();far.rewind()
        var x=q.x(points.first());var y=q.y(points.first())
        var last:Path?=null
        // Counterclockwise in X,Z. The near arc travels right to left.
        for(i in 1..points.lastIndex){
            val nx=q.x(points[i]);val ny=q.y(points[i])
            val line=if(nx<x)near else far
            if(line!==last)line.moveTo(x,y)
            line.lineTo(nx,ny)
            last=line;x=nx;y=ny
        }
        dashed(c,far);solid(c,near)
    }
    private fun line(c:Canvas,points:List<Anchor>,q:Projection,key:String){
        val a=points.first();val b=points.last()
        var x=q.x(a);val y=q.y(a)
        var u=q.x(b);val v=q.y(b)
        if(key=="height"){
            val rail=min(width-10*dp,x+(.415*q.scale).toFloat())
            far.rewind();far.moveTo(x,y);far.lineTo(rail,y)
            far.moveTo(u,v);far.lineTo(rail,v)
            dashed(c,far)
            x=rail;u=rail
        }
        near.rewind();near.moveTo(x,y);near.lineTo(u,v)
        solid(c,near)
        dot(c,x,y);dot(c,u,v)
        if(key=="height" && guide?.changed==true){
            val old=q.y(b.copy(y=checkNotNull(guide).savedHeight))
            paint.color=0xffff7929.toInt()
            paint.strokeWidth=2.5f*dp
            c.drawLine(u+6*dp,old,u+6*dp,v,paint)
            c.drawLine(u+3*dp,old,u+9*dp,old,paint)
        }
    }
    private fun badge(c:Canvas,label:String,color:Int,top:Float){
        val h=textSizePx+12*dp
        val x=12*dp
        val rect=RectF(x,top,x+paint.measureText(label)+32*dp,top+h)
        paint.style=Paint.Style.FILL
        paint.color=if(dark)0xdf27292d.toInt() else 0xeaffffff.toInt()
        c.drawRoundRect(rect,h/2,h/2,paint)
        paint.color=color
        c.drawCircle(x+11*dp,rect.centerY(),3.5f*dp,paint)
        paint.color=if(dark)white else 0xff23252a.toInt()
        c.drawText(label,x+20*dp,rect.centerY()-(paint.ascent()+paint.descent())/2,paint)
    }
    override fun onDraw(canvas:Canvas){
        val g=guide ?: return
        val q=camera ?: return
        val elapsed=android.os.SystemClock.uptimeMillis()-started
        pulse=0f
        if(started>0 && elapsed in 0..600L){
            pulse=1.8f*sin(elapsed* Math.PI/600).toFloat()
            postInvalidateOnAnimation()
        }
        for(trace in g.traces)if(trace.size>2)loop(canvas,trace,q) else line(canvas,trace,q,g.key)
        val label=measures.first{it.key==g.key}.label
        badge(canvas,label,blue,12*dp)
        if(g.changed)badge(canvas,"变化区域",0xffff7929.toInt(),28*dp+textSizePx)
    }
}
