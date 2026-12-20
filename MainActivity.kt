package com.win60rgbstudio

import android.app.Activity
import android.app.PendingIntent
import android.content.*
import android.graphics.Color
import android.hardware.usb.*
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*

class MainActivity : Activity() {
    private val vid = 0x2E3C
    private val pid = 0xC365
    private val permissionAction = "com.win60rgbstudio.USB_PERMISSION"
    private lateinit var usb: UsbManager
    private lateinit var status: TextView
    private lateinit var preview: TextView
    private lateinit var selectedLabel: TextView
    private lateinit var colorBox: LinearLayout
    private var selectedKey = "ESC"
    private var selectedColor = Color.RED
    private var device: UsbDevice? = null
    private var connection: UsbDeviceConnection? = null
    private var iface: UsbInterface? = null
    private var outEndpoint: UsbEndpoint? = null

    private val permissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == permissionAction) {
                if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) connectDevice()
                else status.text = "Chưa được cấp quyền USB. Hãy thử kết nối lại."
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        usb = getSystemService(USB_SERVICE) as UsbManager
        registerReceiver(permissionReceiver, IntentFilter(permissionAction), RECEIVER_NOT_EXPORTED)
        buildUi()
        findKeyboard()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(18, 22, 18, 18); setBackgroundColor(Color.rgb(15,17,22)) }
        fun text(s: String, size: Float, color: Int = Color.WHITE) = TextView(this).apply { text=s; textSize=size; setTextColor(color); setPadding(0,8,0,8) }
        root.addView(text("WIN60 RGB STUDIO", 24f))
        root.addView(text("AULA WIN60HE Standard · USB OTG", 14f, Color.LTGRAY))
        status = text("Đang tìm bàn phím…", 14f, Color.rgb(120,220,160)); root.addView(status)
        val connect = Button(this).apply { text="TÌM / KẾT NỐI WIN60HE"; setOnClickListener { findKeyboard() } }; root.addView(connect)
        root.addView(text("Chọn phím trên sơ đồ", 17f))
        val rows = listOf(
            listOf("ESC","1","2","3","4","5","6","7","8","9","0","-","=","BACK"),
            listOf("TAB","Q","W","E","R","T","Y","U","I","O","P","[","]","\\"),
            listOf("CAPS","A","S","D","F","G","H","J","K","L",";","'","ENTER"),
            listOf("SHIFT","Z","X","C","V","B","N","M",",",".","/","SHIFT"),
            listOf("CTRL","FN","WIN","ALT","SPACE","ALT","MENU","CTRL")
        )
        rows.forEach { row ->
            val line = LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER; setPadding(0,2,0,2) }
            row.forEach { key ->
                val b = TextView(this).apply {
                    text = if (key=="SPACE") "____" else key
                    textSize = if (key.length>4) 8f else 10f
                    gravity=Gravity.CENTER
                    setTextColor(Color.WHITE)
                    setBackgroundColor(if (key==selectedKey) selectedColor else Color.rgb(48,53,64))
                    setPadding(2,12,2,12)
                    setOnClickListener { selectedKey=key; selectedLabel.text="Phím đang chọn: $key"; refreshKeyColors() }
                }
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, if(key=="SPACE") 3.2f else if(key.length>4) 1.5f else 1f); lp.setMargins(2,2,2,2); line.addView(b,lp)
            }
            root.addView(line)
        }
        selectedLabel=text("Phím đang chọn: ESC",15f); root.addView(selectedLabel)
        root.addView(text("Chọn màu",17f))
        colorBox=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER }
        listOf(Color.RED, Color.GREEN, Color.BLUE, Color.CYAN, Color.MAGENTA, Color.YELLOW, Color.WHITE).forEach { c ->
            val swatch=Button(this).apply { text="●"; textSize=20f; setTextColor(c); setOnClickListener { selectedColor=c; refreshKeyColors() } }
            colorBox.addView(swatch, LinearLayout.LayoutParams(0,55,1f))
        }
        root.addView(colorBox)
        preview=text("Xem trước: ESC",14f,Color.LTGRAY); root.addView(preview)
        val applyGlobal=Button(this).apply { text="ÁP DỤNG MÀU TOÀN BÀN PHÍM (THỬ NGHIỆM)"; setOnClickListener { applyGlobalColor() } }; root.addView(applyGlobal)
        val perKey=Button(this).apply { text="ÁP DỤNG RIÊNG PHÍM ĐANG CHỌN"; isEnabled=false; alpha=0.55f }; root.addView(perKey)
        root.addView(text("Lưu ý: bản thử nghiệm mới nhận diện USB và có lệnh màu toàn bàn phím đã được xác minh. Lệnh ghi RGB từng phím của firmware Standard chưa đủ dữ liệu offset để gửi an toàn, nên nút áp dụng riêng từng phím đang khóa. Không cập nhật firmware từ app này.",12f,Color.rgb(255,190,100)))
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun refreshKeyColors() { preview.text = "Xem trước: $selectedKey · #" + Integer.toHexString(selectedColor).takeLast(6).uppercase() }

    private fun findKeyboard() {
        val found = usb.deviceList.values.firstOrNull { it.vendorId==vid && it.productId==pid }
        if (found == null) { status.text="Chưa thấy WIN60HE (VID 2E3C / PID C365). Kiểm tra cáp OTG và nguồn."; return }
        device=found
        if (usb.hasPermission(found)) connectDevice() else {
            val pi=PendingIntent.getBroadcast(this,0,Intent(permissionAction).setPackage(packageName),PendingIntent.FLAG_MUTABLE)
            usb.requestPermission(found,pi); status.text="Đang chờ quyền truy cập USB…"
        }
    }

    private fun connectDevice() {
        val d=device ?: return
        val c=usb.openDevice(d)
        if (c==null) { status.text="Android không mở được thiết bị USB."; return }
        var chosen: UsbInterface?=null; var out: UsbEndpoint?=null
        for (i in 0 until d.interfaceCount) {
            val intf=d.getInterface(i)
            if (intf.interfaceClass==UsbConstants.USB_CLASS_HID) {
                for (e in 0 until intf.endpointCount) if (intf.getEndpoint(e).direction==UsbConstants.USB_DIR_OUT) { chosen=intf; out=intf.getEndpoint(e); break }
            }
            if (chosen!=null) break
        }
        if (chosen==null) { c.close(); status.text="Đã thấy thiết bị nhưng không tìm được HID OUT interface."; return }
        if (!c.claimInterface(chosen,true)) { c.close(); status.text="Không chiếm được giao diện HID."; return }
        connection=c; iface=chosen; outEndpoint=out
        status.text="Đã kết nối WIN60HE qua OTG · sẵn sàng thử màu toàn bàn phím."
    }

    private fun applyGlobalColor() {
        val c=connection
        if (c==null) { status.text="Chưa kết nối bàn phím."; return }
        val r=Color.red(selectedColor).toByte(); val g=Color.green(selectedColor).toByte(); val b=Color.blue(selectedColor).toByte()
        // Verified WIN60HE global static-light command. Report ID 1 + 63-byte payload.
        val payload=ByteArray(63)
        payload[0]=0x07; payload[1]=0x00; payload[2]=0x00; payload[3]=0x00
        payload[4]=0x0e; payload[5]=0x00; payload[6]=0x04; payload[7]=0x03
        payload[8]=r; payload[9]=g; payload[10]=b
        val intf=iface ?: return
        val ep=outEndpoint
        val ok = if (ep!=null) {
            c.bulkTransfer(ep, byteArrayOf(0x01)+payload, 64, 1000) >= 0
        } else {
            c.controlTransfer(0x21,0x09,0x0201,intf.id,payload,63,1000) >= 0
        }
        status.text=if(ok) "Đã gửi lệnh màu toàn bàn phím. Kiểm tra LED." else "Gửi lệnh thất bại; endpoint HID có thể không tương thích trên máy này."
    }

    override fun onDestroy() { try { unregisterReceiver(permissionReceiver) } catch (_:Exception) {}; connection?.releaseInterface(iface); connection?.close(); super.onDestroy() }
}
