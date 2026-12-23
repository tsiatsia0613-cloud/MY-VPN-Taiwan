package tw.myvpn.taiwan

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.ComponentActivity
import android.net.VpnService
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.text.InputType
import androidx.activity.result.contract.ActivityResultContracts
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import com.wireguard.crypto.Key
import com.wireguard.crypto.KeyPair
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.StandardCharsets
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
    private lateinit var generateKeyButton: Button
    private lateinit var copyPublicKeyButton: Button
    private lateinit var publicKeyView: TextView
    private lateinit var serverEndpointInput: EditText
    private lateinit var serverPublicKeyInput: EditText
    private lateinit var clientAddressInput: EditText
    private lateinit var dnsInput: EditText
    private lateinit var buildConfigButton: Button
    private var clientKeyPair: KeyPair? = null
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
            val saved = loadEncryptedBytes("wg-config.enc")
            if (saved != null) {
                tunnelConfig = Config.parse(ByteArrayInputStream(saved))
                showStatus("已恢复本机加密保存的配置，可以连接")
            } else {
                showStatus("请先导入配置，或生成本机设备密钥")
            }
            val privateKeyBytes = loadEncryptedBytes("client-privatekey.enc")
            if (privateKeyBytes != null) {
                val privateKey = Key.fromBase64(String(privateKeyBytes, StandardCharsets.UTF_8))
                clientKeyPair = KeyPair(privateKey)
                refreshPublicKey()
            }
        } catch (e: Exception) {
            tunnelConfig = null
            showStatus("本机加密数据无法读取，请重新导入或检查设备密钥：${e.message ?: "密钥不可用"}")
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
        generateKeyButton = Button(this).apply {
            text = "生成本机设备密钥"
            setOnClickListener { generateClientKeyPair() }
        }
        publicKeyView = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.DKGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 12)
            text = "尚未生成设备公钥"
        }
        copyPublicKeyButton = Button(this).apply {
            text = "复制设备公钥（可提供给管理员）"
            setOnClickListener { copyPublicKey() }
            isEnabled = false
        }
        serverEndpointInput = EditText(this).apply {
            hint = "服务器地址:端口，例如 vpn.example.com:51820"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            singleLine = true
        }
        serverPublicKeyInput = EditText(this).apply {
            hint = "服务器 WireGuard 公钥"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            singleLine = true
        }
        clientAddressInput = EditText(this).apply {
            hint = "分配给本设备的地址，例如 10.66.0.2/32"
            inputType = InputType.TYPE_CLASS_TEXT
            singleLine = true
        }
        dnsInput = EditText(this).apply {
            hint = "DNS（默认 1.1.1.1）"
            inputType = InputType.TYPE_CLASS_TEXT
            setText("1.1.1.1")
            singleLine = true
        }
        buildConfigButton = Button(this).apply {
            text = "在本机生成并保存 VPN 配置"
            setOnClickListener { buildAndSaveConfig() }
        }
        val note = TextView(this).apply {
            text = "设备私钥在本机生成，并使用 Android 系统密钥库加密保存；服务器只需要设备公钥。绝不要分享私钥。卸载应用或清除应用数据后，设备密钥无法恢复，需要重新登记新公钥。"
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
        root.addView(generateKeyButton)
        root.addView(publicKeyView)
        root.addView(copyPublicKeyButton)
        root.addView(serverEndpointInput)
        root.addView(serverPublicKeyInput)
        root.addView(clientAddressInput)
        root.addView(dnsInput)
        root.addView(buildConfigButton)
        root.addView(note)
        val scroll = ScrollView(this).apply { addView(root) }
        setContentView(scroll)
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

    private fun encryptToFile(name: String, plain: ByteArray) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(plain)
        val iv = cipher.iv
        val output = ByteArray(1 + iv.size + encrypted.size)
        output[0] = iv.size.toByte()
        System.arraycopy(iv, 0, output, 1, iv.size)
        System.arraycopy(encrypted, 0, output, 1 + iv.size, encrypted.size)
        File(filesDir, name).writeBytes(output)
    }

    private fun loadEncryptedBytes(name: String): ByteArray? {
        val file = File(filesDir, name)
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

    private fun saveEncryptedConfig(plain: ByteArray) {
        encryptToFile("wg-config.enc", plain)
    }

    private fun generateClientKeyPair() {
        if (clientKeyPair != null || File(filesDir, "client-privatekey.enc").exists()) {
            showStatus("本机已有设备密钥。为避免误换密钥，暂不重复生成。")
            return
        }
        try {
            val pair = KeyPair()
            val privateBytes = pair.getPrivateKey().toBase64().toByteArray(StandardCharsets.UTF_8)
            encryptToFile("client-privatekey.enc", privateBytes)
            clientKeyPair = pair
            refreshPublicKey()
            showStatus("设备密钥已在本机生成并加密保存。请只复制公钥给管理员。")
        } catch (e: Exception) {
            showStatus("生成设备密钥失败：${e.message ?: "未知错误"}")
        }
    }

    private fun buildAndSaveConfig() {
        val pair = clientKeyPair
        if (pair == null) {
            showStatus("请先生成本机设备密钥")
            return
        }
        try {
            val endpoint = serverEndpointInput.text.toString().trim()
            val serverKeyText = serverPublicKeyInput.text.toString().trim()
            val address = clientAddressInput.text.toString().trim()
            val dns = dnsInput.text.toString().trim().ifBlank { "1.1.1.1" }
            require(endpoint.matches(Regex("^[A-Za-z0-9.-]+:[0-9]{1,5}$"))) { "服务器地址格式应为 域名或IP:端口" }
            val port = endpoint.substringAfterLast(':').toInt()
            require(port in 1..65535) { "服务器端口必须在 1–65535 之间" }
            val serverKey = Key.fromBase64(serverKeyText)
            require(serverKey.toBase64() == serverKeyText) { "服务器公钥格式不正确" }
            require(address.matches(Regex("^(?:[0-9]{1,3}\\.){3}[0-9]{1,3}/(?:[0-9]|[12][0-9]|3[0-2])$"))) { "设备地址格式应为 IPv4/掩码，例如 10.66.0.2/32" }
            val ip = address.substringBefore('/').split('.').map { it.toInt() }
            require(ip.all { it in 0..255 }) { "设备 IPv4 地址无效" }
            require(dns.matches(Regex("^(?:[0-9]{1,3}\\.){3}[0-9]{1,3}$")) && dns.split('.').all { it.toInt() in 0..255 }) { "DNS 必须填写有效 IPv4 地址" }
            val configText = """[Interface]
PrivateKey = ${pair.getPrivateKey().toBase64()}
Address = $address
DNS = $dns

[Peer]
PublicKey = $serverKeyText
Endpoint = $endpoint
AllowedIPs = 0.0.0.0/0, ::/0
PersistentKeepalive = 25
"""
            val bytes = configText.toByteArray(StandardCharsets.UTF_8)
            val parsed = Config.parse(ByteArrayInputStream(bytes))
            saveEncryptedConfig(bytes)
            tunnelConfig = parsed
            showStatus("配置已在本机生成并加密保存。IPv4 经 VPN 转发；IPv6 会被导入隧道，当前服务器未配置 IPv6 出口时可能无法访问 IPv6 网站。")
            updateButtons()
        } catch (e: Exception) {
            showStatus("生成配置失败：${e.message ?: "请检查填写内容"}")
        }
    }

    private fun refreshPublicKey() {
        val publicKey = clientKeyPair?.getPublicKey()?.toBase64()
        publicKeyView.text = publicKey ?: "尚未生成设备公钥"
        copyPublicKeyButton.isEnabled = publicKey != null
        generateKeyButton.isEnabled = publicKey == null
    }

    private fun copyPublicKey() {
        val publicKey = clientKeyPair?.getPublicKey()?.toBase64() ?: return
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("MY VPN public key", publicKey))
        showStatus("设备公钥已复制。只把这段公钥提供给管理员，不要复制或发送私钥。")
    }

    private fun showStatus(message: String) {
        status.text = message
    }

    private fun updateButtons() {
        val hasConfig = tunnelConfig != null
        if (::generateKeyButton.isInitialized) generateKeyButton.isEnabled = clientKeyPair == null && !File(filesDir, "client-privatekey.enc").exists()
        if (::copyPublicKeyButton.isInitialized) copyPublicKeyButton.isEnabled = clientKeyPair != null
        importButton.isEnabled = !tunnelUp
        connectButton.isEnabled = hasConfig && !tunnelUp
        disconnectButton.isEnabled = tunnelUp
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
