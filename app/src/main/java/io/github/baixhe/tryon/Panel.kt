package io.github.baixhe.tryon

import androidx.compose.ui.platform.ComposeView
import top.yukonga.miuix.kmp.basic.Slider

internal fun FitActivity.drawPanel(view:ComposeView,p:PanelInfo){
    view.setContent {
        Lite {
            Group(categories,p.group,::chooseGroup)
            Group(p.fields,p.index,::chooseField)
            Heading(p.value,p.caption,"输入",::enter)
            Slider(progress=p.fraction){slide(it)}
            Note(p.guide)
            Group(listOf("取消","恢复默认","保存"),2,::action)
        }
    }
}
