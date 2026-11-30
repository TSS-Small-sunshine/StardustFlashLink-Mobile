package top.tssplus.stardustflashlink.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import top.tssplus.stardustflashlink.core.LoginOutcome
import top.tssplus.stardustflashlink.data.Prefs
import top.tssplus.stardustflashlink.net.DrcomClient
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 单页 MVP：状态卡片 + 账号配置 + 操作日志。
 * 后续拆成「状态 / 配置 / 日志」三屏，用 NavigationBar 切换。
 */
@Composable
fun HomeScreen() {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val client = remember { DrcomClient(context) }
    val scope = rememberCoroutineScope()
    val time = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    var account by remember { mutableStateOf(prefs.account) }
    var password by remember { mutableStateOf(prefs.password) }
    var gateway by remember { mutableStateOf(prefs.gateway) }

    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("未检查") }
    var log by remember { mutableStateOf("") }

    fun append(line: String) {
        log = "[" + time.format(Date()) + "] " + line + "\n" + log
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("星尘闪连", style = MaterialTheme.typography.headlineSmall)
            Text(
                "StardustFlashLink · v2.0.0.0",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("当前状态", style = MaterialTheme.typography.labelMedium)
                    Text(status, style = MaterialTheme.typography.titleLarge)
                }
            }

            OutlinedTextField(
                value = gateway,
                onValueChange = { gateway = it },
                label = { Text("网关") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = account,
                onValueChange = { account = it },
                label = { Text("账号") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("密码") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    enabled = !busy && account.isNotBlank() && password.isNotBlank(),
                    modifier = Modifier.weight(1f),
                    onClick = {
                        prefs.gateway = gateway
                        prefs.account = account
                        prefs.password = password
                        busy = true
                        status = "正在登录…"
                        scope.launch {
                            try {
                                append("开始探测门户参数…")
                                val params = client.discover()
                                if (!params.isLoginReady) {
                                    append("没拿到完整参数（ip/mac/ac）")
                                    status = "参数发现失败"
                                    return@launch
                                }
                                append("参数就绪：ip=" + params.userIp + " ac=" + params.acName)
                                val outcome = client.login(
                                    gateway = gateway,
                                    params = params,
                                    account = account,
                                    password = password,
                                    terminalType = prefs.terminalType,
                                )
                                val text = when (outcome) {
                                    is LoginOutcome.Success -> "在线"
                                    is LoginOutcome.AlreadyOnline -> "已在线"
                                    is LoginOutcome.AcAuthFailed -> "AC 认证失败（参数问题）"
                                    is LoginOutcome.BadCredentials -> "账号或密码错误"
                                    is LoginOutcome.PcTerminalLimit -> "被归成 PC 终端（实现错误）"
                                    is LoginOutcome.Failed -> "失败：" + outcome.message
                                }
                                status = text
                                append("登录结果：" + text)
                            } catch (t: Throwable) {
                                status = "异常"
                                append("异常：" + (t.message ?: t.javaClass.simpleName))
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.height(18.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text("立即登录")
                    }
                }
                OutlinedButton(
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        busy = true
                        scope.launch {
                            try {
                                val online = client.isOnline(gateway)
                                status = if (online) "在线" else "离线"
                                append("状态检查：" + status)
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) {
                    Text("检查状态")
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text("日志", style = MaterialTheme.typography.labelMedium)
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = log.ifEmpty { "（还没有操作）" },
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
    }
}
