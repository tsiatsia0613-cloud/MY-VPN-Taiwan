package tw.myvpn.taiwan

import android.app.Activity
import androidx.activity.ComponentActivity
import android.net.VpnService
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import java.io.ByteArrayInputStream
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var backend: GoBackend
    private lateinit var status: TextView
    private lateinit var importButton: Button
    private lateinit var connectButton: Button
    private lateinit var disconnectButton: Button
    private var tunnelConfig: Config? = null
    @Volatile private var tunnelUp = false

    private val tunnel = object : Tunnel {
        override fun getName(): String = "myvpn"

        override fun onStateChange(newState: Tunnel.State) {
            tunnelUp = newState == Tunnel.State.UP
            runOnUiThread { updateButtons() }
        }
    }

    private val vpnPermission = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (it.resultCode == Activity.RESULT_OK) {
            connectTunnel()
        } else {
            showStatus("未获得 VPN 授权")
        }
    }

    private val configPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("无法读取配置文件")
                val parsed = Config.parse(ByteArrayInputStream(bytes))
                tunnelConfig = parsed
                showStatus("配置已导入，可以连接")
                updateButtons()
            } catch (e: Exception) {
                tunnelConfig = null
                showStatus("配置导入失败：${e.message ?: "文件格式不正确"}")
                updateButtons()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        backend = GoBackend(applicationContext)
        buildScreen()
        showStatus("请先导入 WireGuard 配置文件")
        updateButtons()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 48, 32, 48)
            setBackgroundColor(Color.rgb(245, 247, 250))
        }

        val title = TextView(this).apply {
            text = "MY VPN"
            textSize = 28f
            setTextColor(Color.rgb(25, 45, 75))
            gravity = Gravity.CENTER
        }
        status = TextView(this).apply {
            textSize = 16f
            setTextColor(Color.DKGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 28, 0, 28)
        }
        importButton = Button(this).apply {
            text = "导入 WireGuard 配置"
            setOnClickListener { configPicker.launch(arrayOf("*/*")) }
        }
        connectButton = Button(this).apply {
            text = "连接"
            setOnClickListener { requestVpnPermissionAndConnect() }
        }
        disconnectButton = Button(this).apply {
            text = "断开连接"
            setOnClickListener { disconnectTunnel() }
        }
        val note = TextView(this).apply {
            text = "配置文件由管理员安全提供。导入的配置仅保存在本次运行内存中，关闭应用后需要重新导入。请勿把配置文件或私钥发给他人。"
            textSize = 13f
            setTextColor(Color.GRAY)
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 0)
        }

        root.addView(title)
        root.addView(status)
        root.addView(importButton)
        root.addView(connectButton)
        root.addView(disconnectButton)
        root.addView(note)
        setContentView(root)
    }

    private fun requestVpnPermissionAndConnect() {
        val config = tunnelConfig
        if (config == null) {
            showStatus("请先导入配置文件")
            return
        }
        val intent = VpnService.prepare(this)
        if (intent != null) {
            vpnPermission.launch(intent)
        } else {
            connectTunnel()
        }
    }

    private fun connectTunnel() {
        val config = tunnelConfig ?: return
        showStatus("正在连接…")
        worker.execute {
            try {
                backend.setState(tunnel, Tunnel.State.UP, config)
                runOnUiThread { showStatus("VPN 已连接") }
            } catch (e: Exception) {
                runOnUiThread { showStatus("连接失败：${e.message ?: "请检查配置"}") }
            }
            runOnUiThread { updateButtons() }
        }
    }

    private fun disconnectTunnel() {
        showStatus("正在断开…")
        worker.execute {
            try {
                backend.setState(tunnel, Tunnel.State.DOWN, null)
                runOnUiThread { showStatus("已断开连接") }
            } catch (e: Exception) {
                runOnUiThread { showStatus("断开失败：${e.message ?: "未知错误"}") }
            }
            runOnUiThread { updateButtons() }
        }
    }

    private fun showStatus(message: String) {
        status.text = message
    }

    private fun updateButtons() {
        val hasConfig = tunnelConfig != null
        importButton.isEnabled = !tunnelUp
        connectButton.isEnabled = hasConfig && !tunnelUp
        disconnectButton.isEnabled = tunnelUp
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
