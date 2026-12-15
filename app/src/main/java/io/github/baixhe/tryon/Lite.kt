package io.github.baixhe.tryon

import android.app.Activity
import android.content.res.Configuration
import androidx.compose.runtime.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.core.view.WindowCompat
import top.yukonga.miuix.kmp.theme.*
import top.yukonga.miuix.kmp.basic.Text

fun Activity.darkUi():Boolean = when(getSharedPreferences("lite",0).getInt("mode",0)) {
    1->false
    2->true
    else->resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK==Configuration.UI_MODE_NIGHT_YES
}
fun Activity.applyLite() {
    val dark=darkUi()
    setTheme(if(dark) android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar)
    WindowCompat.setDecorFitsSystemWindows(window,false)
    window.statusBarColor=android.graphics.Color.TRANSPARENT
    window.navigationBarColor=android.graphics.Color.TRANSPARENT
    val controller=WindowCompat.getInsetsController(window,window.decorView)
    controller.isAppearanceLightStatusBars=!dark
    controller.isAppearanceLightNavigationBars=!dark
}
private fun palette(dark:Boolean):MiuixColor {
    val ink=if(dark) Color.White else Color.Black
    val paper=if(dark) Color.Black else Color.White
    val panel=if(dark) Color(0xff191919) else Color(0xfff4f4f4)
    val dim=if(dark) Color(0xffaaaaaa) else Color(0xff656565)
    val line=if(dark) Color(0xff323232) else Color(0xffe5e5e5)
    return MiuixColor(
        primary=ink,
        onPrimary=paper,
        primaryVariant=ink,
        onPrimaryVariant=paper,
        disabledPrimary=line,
        disabledOnPrimary=dim,
        disabledPrimaryButton=line,
        disabledOnPrimaryButton=dim,
        disabledPrimarySlider=line,
        primaryContainer=panel,
        onPrimaryContainer=ink,
        secondary=ink,
        onSecondary=paper,
        secondaryVariant=panel,
        onSecondaryVariant=ink,
        disabledSecondary=line,
        disabledOnSecondary=dim,
        disabledSecondaryVariant=line,
        disabledOnSecondaryVariant=dim,
        secondaryContainer=panel,
        onSecondaryContainer=ink,
        secondaryContainerVariant=panel,
        onSecondaryContainerVariant=ink,
        tertiaryContainer=panel,
        onTertiaryContainer=ink,
        tertiaryContainerVariant=panel,
        background=paper,
        onBackground=ink,
        onBackgroundVariant=dim,
        surface=panel,
        onSurface=ink,
        surfaceVariant=panel,
        onSurfaceVariantDialog=ink,
        onSurfaceVariantSummary=dim,
        onSurfaceVariantActions=ink,
        disabledOnSurface=dim,
        outline=line,
        dividerLine=line,
        surfaceContainer=panel,
        onSurfaceContainer=ink,
        onSurfaceContainerVariant=ink,
        surfaceContainerHigh=panel,
        onSurfaceContainerHigh=ink,
        surfaceContainerHighest=panel,
        onSurfaceContainerHighest=ink,
    )
}
@Composable fun Activity.Lite(content:@Composable ColumnScope.()->Unit) {
    val dark=darkUi()
    MiuixTheme(colorScheme=remember(dark){palette(dark)}) {
        Column(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal=18.dp,vertical=8.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp),content=content)
    }
}
@Composable fun Heading(label:String,caption:String,action:String="",onClick:()->Unit={}) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(caption,fontSize=12.sp,letterSpacing=1.sp,color=MiuixTheme.colorScheme.onBackgroundVariant)
            Text(label,fontSize=30.sp,fontWeight=FontWeight.Bold)
        }
        if(action.isNotBlank()) Pill(action,false,Modifier,onClick)
    }
}
@Composable fun Pill(label:String,selected:Boolean=false,modifier:Modifier=Modifier,click:()->Unit) {
    val palette=MiuixTheme.colorScheme
    val v=LocalView.current
    Box(modifier.clip(RoundedCornerShape(26.dp)).background(if(selected) palette.primary else palette.surface)
        .clickable { v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); click() }
        .heightIn(min=44.dp).padding(horizontal=9.dp,vertical=6.dp),contentAlignment=Alignment.Center) {
        Text(label,fontSize=14.sp,maxLines=1,fontWeight=FontWeight.Medium,
            color=if(selected) palette.onPrimary else palette.onBackground)
    }
}
@Composable fun Group(labels:List<String>,active:Int=-1,tap:(Int)->Unit) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        labels.forEachIndexed { i,s->Pill(s,active==i,Modifier.weight(1f)){tap(i)} }
    }
}
@Composable fun Note(s:String) {
    Text(s,fontSize=13.sp,lineHeight=19.sp,color=MiuixTheme.colorScheme.onBackgroundVariant)
}
