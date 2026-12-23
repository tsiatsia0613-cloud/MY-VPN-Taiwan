package tw.myvpn.taiwan

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 48, 32, 48)
            setBackgroundColor(Color.rgb(245, 247, 250))
        }

        val title = TextView(this).apply {
            text = "MY VPN Taiwan"
            textSize = 28f
            setTextColor(Color.rgb(25, 45, 75))
            gravity = Gravity.CENTER
        }
        val status = TextView(this).apply {
            text = "尚未配置台湾服务器"
            textSize = 16f
            setTextColor(Color.DKGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 28, 0, 28)
        }
        val connect = Button(this).apply {
            text = "连接（等待服务器配置）"
            isEnabled = false
        }
        val note = TextView(this).apply {
            text = "项目初始化版本 0.1.0\n当前为界面骨架，尚未建立 VPN 隧道。服务器部署和 WireGuard 接入完成后才会开放连接。"
            textSize = 13f
            setTextColor(Color.GRAY)
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 0)
        }

        root.addView(title)
        root.addView(status)
        root.addView(connect)
        root.addView(note)
        setContentView(root)
    }
}
