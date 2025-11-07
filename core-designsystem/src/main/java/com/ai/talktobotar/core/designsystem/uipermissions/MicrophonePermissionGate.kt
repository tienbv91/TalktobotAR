package com.ai.talktobotar.core.designsystem.uipermissions

import android.Manifest
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

enum class MicPermStateMain {
    GRANTED,
    DENIED_CAN_ASK,     // chưa cấp, còn có thể xin tiếp (nên show rationale)
    DENIED_PERMANENT    // user chọn "Don't ask again" -> phải mở Cài đặt
}

@Composable
fun MicrophonePermissionGate(
    onGrantedContent: @Composable () -> Unit
) {
    val context = LocalContext.current
    // Dùng cast an toàn để không crash trong Preview
    val activity = context as? Activity

    var askedOnce by rememberSaveable { mutableStateOf(false) }
    var state by remember {
        mutableStateOf(
            if (context.isPermissionGranted(Manifest.permission.RECORD_AUDIO))
                MicPermStateMain.GRANTED else MicPermStateMain.DENIED_CAN_ASK
        )
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        askedOnce = true
        state = when {
            granted -> MicPermStateMain.GRANTED
            activity?.isPermissionPermanentlyDenied(Manifest.permission.RECORD_AUDIO) == true ->
                MicPermStateMain.DENIED_PERMANENT
            else -> MicPermStateMain.DENIED_CAN_ASK
        }
    }

    if (state == MicPermStateMain.GRANTED) {
        onGrantedContent()
        return
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            when (state) {
                MicPermStateMain.DENIED_CAN_ASK -> {
                    Text("Ứng dụng cần quyền Micro để thu âm và trò chuyện giọng nói.")
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = {
                            // TODO: Điều hướng trải nghiệm không cần mic nếu muốn
                        }) { Text("Tiếp tục không cần mic") }

                        Button(onClick = {
                            launcher.launch(Manifest.permission.RECORD_AUDIO)
                        }) { Text("Cho phép Micro") }
                    }
                }
                MicPermStateMain.DENIED_PERMANENT -> {
                    Text("Bạn đã từ chối quyền Micro. Hãy mở Cài đặt để cấp quyền.")
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = {
                            // TODO: Trải nghiệm không cần mic
                        }) { Text("Tiếp tục không cần mic") }

                        Button(onClick = {
                            // Chỉ mở Settings khi có Activity/Context thật (Preview có thể null)
                            context.openAppSettings()
                        }) { Text("Mở Cài đặt") }
                    }
                }
                else -> Unit
            }

            if (!askedOnce) {
                Spacer(Modifier.height(16.dp))
                OutlinedButton(onClick = {
                    launcher.launch(Manifest.permission.RECORD_AUDIO)
                }) { Text("Xin quyền ngay") }
            }
        }
    }
}
