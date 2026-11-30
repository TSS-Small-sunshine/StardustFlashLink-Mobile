package top.tssplus.stardustflashlink.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import top.tssplus.stardustflashlink.R
import top.tssplus.stardustflashlink.data.Prefs
import top.tssplus.stardustflashlink.service.KeepAliveService

/**
 * 配置页：写 [Prefs]，并让改动立刻生效。
 *
 * 保存时顺手驱动服务：常驻开关本身就是「服务该不该跑」的意图，
 * 凭据/网关变了则让正在跑的服务放弃当前等待、立刻重试一轮（顺带清掉 Halt）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfigScreen(
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }

    var gateway by remember { mutableStateOf(prefs.gateway) }
    var account by remember { mutableStateOf(prefs.account) }
    var password by remember { mutableStateOf(prefs.password) }
    var mobileTerminal by remember { mutableStateOf(prefs.terminalType != Prefs.TERMINAL_PC) }
    var keepAlive by remember { mutableStateOf(prefs.keepAliveEnabled) }
    var autoStart by remember { mutableStateOf(prefs.autoStartOnBoot) }
    var passwordVisible by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.tab_config), style = MaterialTheme.typography.headlineSmall)

        OutlinedTextField(
            value = gateway,
            onValueChange = { gateway = it },
            label = { Text(stringResource(R.string.label_gateway)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = account,
            onValueChange = { account = it },
            label = { Text(stringResource(R.string.label_account)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text(stringResource(R.string.label_password)) },
            singleLine = true,
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                TextButton(onClick = { passwordVisible = !passwordVisible }) {
                    Text(stringResource(if (passwordVisible) R.string.action_hide else R.string.action_show))
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )

        Text(stringResource(R.string.label_terminal_type), style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = mobileTerminal,
                onClick = { mobileTerminal = true },
                label = { Text(stringResource(R.string.terminal_mobile)) },
            )
            FilterChip(
                selected = !mobileTerminal,
                onClick = { mobileTerminal = false },
                label = { Text(stringResource(R.string.terminal_pc)) },
            )
        }

        SwitchRow(
            label = stringResource(R.string.label_keep_alive),
            checked = keepAlive,
            onCheckedChange = { keepAlive = it },
        )
        SwitchRow(
            label = stringResource(R.string.label_auto_start),
            checked = autoStart,
            onCheckedChange = { autoStart = it },
        )

        Button(
            onClick = {
                prefs.gateway = gateway.trim().ifBlank { Prefs.DEFAULT_GATEWAY }
                prefs.account = account
                prefs.password = password
                prefs.terminalType = if (mobileTerminal) Prefs.TERMINAL_MOBILE else Prefs.TERMINAL_PC
                prefs.keepAliveEnabled = keepAlive
                prefs.autoStartOnBoot = autoStart
                // 保存即生效：常驻开关驱动服务；凭据变化让在跑的服务立刻重试一轮。
                // 个别 OEM 会拒绝后台启动前台服务，失败也不影响配置已落盘。
                runCatching {
                    if (keepAlive && prefs.isConfigured) {
                        KeepAliveService.ensureRunning(context)
                        KeepAliveService.retryNow(context)
                    } else if (!keepAlive) {
                        KeepAliveService.stop(context)
                    }
                }
                Toast.makeText(context, R.string.toast_saved, Toast.LENGTH_SHORT).show()
                onSaved()
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.action_save)) }

        Text(
            text = stringResource(R.string.config_note_password),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.config_note_rest),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
