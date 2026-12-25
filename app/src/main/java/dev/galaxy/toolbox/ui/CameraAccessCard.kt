package dev.galaxy.toolbox.ui

import android.Manifest
import androidx.compose.runtime.Composable

@Composable internal fun CameraAccessCard(busy: Boolean, onRefresh: () -> Unit) {
    val permission = rememberPermissionRequest(listOf(Manifest.permission.CAMERA), onChange = { onRefresh() })
    InfoCard("相機資料存取") {
        GalaxyText(if (permission.granted) "已允許相機資訊存取" else "部分詳細欄位需要相機權限；不允許也可查看公開資料。", color = Muted, style = GalaxyTypography.bodySmall)
        GalaxyText("感光元件識別字僅在廠商公開對應欄位時顯示。", color = Muted, style = GalaxyTypography.bodySmall)
        GalaxyText("權限只用來讀最短對焦距離和感光元件識別字，不會拍照。", color = Muted, style = GalaxyTypography.bodySmall)
        GalaxyTextButton(enabled = !busy, onClick = { if (permission.granted) onRefresh() else permission.ask() }) {
            GalaxyText(if (busy) "讀取中…" else if (permission.granted) "重新讀取相機資訊" else "允許讀取完整相機資訊")
        }
        if (permission.blocked) PermissionSettings(permission)
    }
}
