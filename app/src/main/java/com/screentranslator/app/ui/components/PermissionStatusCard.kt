package com.screentranslator.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.ScreenshotMonitor
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.screentranslator.app.ui.PermissionSnapshot
import com.screentranslator.app.ui.theme.SuccessGreen
import com.screentranslator.app.ui.theme.SuccessGreenContainer
import com.screentranslator.app.ui.theme.WarningAmber
import com.screentranslator.app.ui.theme.WarningAmberContainer

@Composable
fun PermissionStatusCard(
    permissions: PermissionSnapshot,
    onOpenOverlaySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onToggleScreenCapture: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "权限状态",
                    style = MaterialTheme.typography.titleMedium
                )
                val coreReadyCount = listOf(
                    permissions.overlayGranted,
                    permissions.accessibilityEnabled,
                    permissions.screenCaptureReady
                ).count { it }
                StatusChip(
                    text = "$coreReadyCount / 3 就绪",
                    isOk = coreReadyCount == 3
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            PermissionRow(
                icon = Icons.Rounded.Layers,
                title = "悬浮窗权限",
                subtitle = "用于显示全局悬浮球与原位译文卡片",
                granted = permissions.overlayGranted,
                buttonText = if (permissions.overlayGranted) "查看" else "去开启",
                onClick = onOpenOverlaySettings
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 10.dp),
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
            )

            PermissionRow(
                icon = Icons.Rounded.AccessibilityNew,
                title = "无障碍服务（优先方案）",
                subtitle = "快速读取原生文字节点与坐标，省电高效",
                granted = permissions.accessibilityEnabled,
                buttonText = if (permissions.accessibilityEnabled) "查看" else "去开启",
                onClick = onOpenAccessibilitySettings
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 10.dp),
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
            )

            PermissionRow(
                icon = Icons.Rounded.ScreenshotMonitor,
                title = "屏幕录制（OCR 兜底）",
                subtitle = "用于游戏、漫画及图片内嵌文字识别",
                granted = permissions.screenCaptureReady,
                grantedLabel = "已就绪",
                pendingLabel = "未授权",
                buttonText = if (permissions.screenCaptureReady) "停止" else "去授权",
                onClick = onToggleScreenCapture
            )

            if (!permissions.notificationsGranted) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 10.dp),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                )
                PermissionRow(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "通知权限（建议开启）",
                    subtitle = "Android 13+ 显示前台服务状态与快捷按钮",
                    granted = false,
                    pendingLabel = "未授权",
                    buttonText = "授权",
                    onClick = onRequestNotificationPermission
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    grantedLabel: String = "已开启",
    pendingLabel: String = "未开启",
    buttonText: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (granted) SuccessGreenContainer else WarningAmberContainer,
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (granted) SuccessGreen else WarningAmber,
                modifier = Modifier
                    .padding(9.dp)
                    .size(22.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (granted) grantedLabel else pendingLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (granted) SuccessGreen else WarningAmber,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        FilledTonalButton(
            onClick = onClick,
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(text = buttonText, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun StatusChip(text: String, isOk: Boolean) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (isOk) SuccessGreenContainer else MaterialTheme.colorScheme.primaryContainer
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isOk) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = if (isOk) SuccessGreen else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = if (isOk) Color(0xFF166534) else MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}
