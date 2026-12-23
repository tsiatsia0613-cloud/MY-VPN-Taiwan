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
import java.io.File
import java.security.KeyStore
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties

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
        if (it.resultCode == Activity.RESULT_OK) connectTunnel()
        else showStatus("未获得 VPN 授权")
    }

    private val configPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("无法读取配置文件")
                val parsed = Config.parse(ByteArrayInputStream(bytes))
                saveEncryptedConfig(bytes)
                tunnelConfig = parsed
                showStatus("配置已安全保存，可以连接")
                updateButtons()
            } catch (e: Exception) {
                showStatus("导入失败：${e.message ?: "文件格式不正确"}")
                updateButtons()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        backend = GoBackend(applicationContext)
        buildScreen()
        try {
            val saved = loadEncryptedConfig()
            if (saved != null) {
                tunnelConfig = Config.parse(ByteArrayInputStream(saved))
                showStatus("已恢复本机加密保存的配置，可以连接")
            } else {
                showStatus("请先导入 WireGuard 配置文件")
            }
        } catch (e: Exception) {
            tunnelConfig = null
            showStatus("本机配置无法解密，请重新导入：${e.message ?: "密钥不可用"}")
        }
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
            text = "导入 / 更换 WireGuard 配置"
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
            text = "配置使用 Android 系统密钥库加密保存在本机，不会上传。请勿分享配置文件或私钥。卸载应用或清除应用数据后，需要重新导入配置。"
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
        if (tunnelConfig == null) {
            showStatus("请先导入配置文件")
            return
        }
        val intent = VpnService.prepare(this)
        if (intent != null) vpnPermission.launch(intent) else connectTunnel()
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

    private fun getOrCreateKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val alias = "myvpn_config_key"
        val existing = store.getKey(alias, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun saveEncryptedConfig(plain: ByteArray) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(plain)
        val iv = cipher.iv
        val output = ByteArray(1 + iv.size + encrypted.size)
        output[0] = iv.size.toByte()
        System.arraycopy(iv, 0, output, 1, iv.size)
        System.arraycopy(encrypted, 0, output, 1 + iv.size, encrypted.size)
        File(filesDir, "wg-config.enc").writeBytes(output)
    }

    private fun loadEncryptedConfig(): ByteArray? {
        val file = File(filesDir, "wg-config.enc")
        if (!file.exists()) return null
        val stored = file.readBytes()
        if (stored.isEmpty()) throw IllegalStateException("加密文件为空")
        val ivLength = stored[0].toInt() and 0xff
        if (ivLength !in 12..16 || stored.size <= 1 + ivLength) {
            throw IllegalStateException("加密文件格式错误")
        }
        val iv = stored.copyOfRange(1, 1 + ivLength)
        val encrypted = stored.copyOfRange(1 + ivLength, stored.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return cipher.doFinal(encrypted)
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
