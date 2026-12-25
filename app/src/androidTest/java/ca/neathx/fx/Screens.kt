package ca.neathx.fx

import android.app.UiAutomation
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File

/** Drives the app and widget on an emulator and saves screenshots (see tools/screens.sh). */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class Screens {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app: Context = inst.targetContext.applicationContext
    private val ui: UiAutomation = inst.uiAutomation
    private val device = UiDevice.getInstance(inst)
    private val prefix = InstrumentationRegistry.getArguments().getString("prefix", "")
    private val out = File(app.filesDir, "shots").apply { mkdirs() }

    private fun save(name: String, b: Bitmap) =
        File(out, "$prefix$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }

    private fun shot(name: String, wait: Long = 900) {
        Thread.sleep(wait)
        save(name, ui.takeScreenshot())
    }

    private fun open(from: String = "THB", to: String = "CAD", mode: Fx.Mode = Fx.Mode.DARK, style: Fx.DarkStyle = Fx.DarkStyle.GRAPHITE) {
        Fx.setTheme(app, mode, style)
        Fx.setPair(app, from, to)
        if (Fx.load(app).rates.isEmpty()) assertTrue("rates download", Fx.fetch(app))
        assertTrue("history download $from $to", Fx.fetchHistory(app, from, to))
        app.startActivity(Intent(app, CalculatorActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        val opened = device.wait(Until.hasObject(By.desc("Swap currencies").pkg(app.packageName)), 15000)
        if (!opened) shot("failed-to-open", 0)
        assertTrue("app opened", opened)
        Thread.sleep(500)
    }

    private fun press(vararg keys: String) = keys.forEach { k ->
        (device.findObject(By.desc(k)) ?: device.findObject(By.text(k))).click()
        Thread.sleep(80)
    }

    @Test fun a_firstOpen() {
        app.getSharedPreferences("fx", 0).edit().clear().commit()
        open()
        shot("01-graphite")
    }

    @Test fun b_typing() {
        open()
        press("1", "2", "5", "0", "Plus", "3", "0", "0")
        shot("02-sum")
        device.executeShellCommand("settings put global animator_duration_scale 10")
        val swap = device.findObject(By.desc("Swap currencies")).visibleCenter
        device.executeShellCommand("input tap ${swap.x} ${swap.y}")
        for (i in 1..4) shot("03-swapping$i", 350)
        Thread.sleep(6000)
        device.executeShellCommand("settings put global animator_duration_scale 1")
        shot("04-swapped")
    }

    @Test fun c_extras() {
        open(style = Fx.DarkStyle.MIDNIGHT)
        press("2", "4", "0", "0")
        device.findObject(By.text("Tip")).click()
        shot("05-tip-sheet")
        device.findObject(By.text("10%")).click()
        Thread.sleep(400)
        device.findObject(By.text("Split")).click()
        Thread.sleep(500)
        device.findObject(By.text("3 people")).click()
        Thread.sleep(400)
        device.findObject(By.text("Card fee")).click()
        shot("06-fee-sheet")
        device.findObject(By.text("2.5%")).click()
        shot("07-midnight-extras")
        Fx.setCardFee(app, 0.0)
    }

    @Test fun d_light() {
        open("JPY", "CAD", Fx.Mode.LIGHT)
        shot("08-light-yen")
        open("THB", "CAD", Fx.Mode.LIGHT)
        shot("09-light")
        press("1", "2", "3", "4", "5", "6", "7", "8", "9")
        shot("10-long")
        device.findObject(By.desc("Settings")).click()
        shot("11-settings")
        device.pressBack()
        Thread.sleep(400)
        device.findObject(By.descContains("Thai")).click()
        shot("12-picker")
        device.wait(Until.findObject(By.clazz("android.widget.EditText")), 4000)?.text = "yen"
        shot("13-search")
    }

    private fun night(on: Boolean): Context {
        val c = Configuration(app.resources.configuration)
        c.uiMode = (c.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
            if (on) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        return app.createConfigurationContext(c)
    }

    private fun widget(name: String, layout: Int, w: Int, h: Int, dark: Boolean): View {
        val context = night(dark)
        lateinit var view: View
        inst.runOnMainSync {
            val d = app.resources.displayMetrics.density
            val parent = FrameLayout(context)
            view = FxWidgetProvider.build(app, layout, FxWidgetProvider.art(app)).apply(context, parent)
            parent.addView(view, FrameLayout.LayoutParams((w * d).toInt(), (h * d).toInt()))
            repeat(2) {
                parent.measure(View.MeasureSpec.makeMeasureSpec((w * d).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((h * d).toInt(), View.MeasureSpec.EXACTLY))
                parent.layout(0, 0, parent.measuredWidth, parent.measuredHeight)
            }
            val b = Bitmap.createBitmap(parent.width, parent.height, Bitmap.Config.ARGB_8888)
            Canvas(b).apply {
                drawColor(if (dark) Color.rgb(60, 70, 90) else Color.rgb(190, 205, 215))
                parent.draw(this)
            }
            save(name, b)
        }
        return view
    }

    @Test fun e_widgetLayouts() {
        open(mode = Fx.Mode.AUTO)
        widget("w1-large-dark", R.layout.widget_large, 340, 230, true)
        widget("w2-large-light", R.layout.widget_large, 340, 230, false)
        widget("w3-large-min", R.layout.widget_large, 250, 200, true)
        widget("w4-medium", R.layout.widget_medium, 340, 150, true)
        widget("w5-medium-min", R.layout.widget_medium, 250, 118, false)
        widget("w6-small", R.layout.widget_small, 160, 150, true)
        widget("w7-small-min", R.layout.widget_small, 100, 50, false)
        listOf(1000.0, 500.0, 100.0).forEach { Fx.addToCount(app, it) }
        Fx.setTheme(app, Fx.Mode.DARK, Fx.DarkStyle.MIDNIGHT)
        val v = widget("w8-counted", R.layout.widget_large, 340, 230, false)
        assertEquals("1,600 THB", v.findViewById<TextView>(R.id.amount).text.toString())
        Fx.setPair(app, "VND", "CAD")
        widget("w9-dong", R.layout.widget_large, 300, 210, true)
        Fx.setPair(app, "XAF", "ISK")
        widget("w10-unlisted", R.layout.widget_large, 300, 210, true)
    }

    /** The launcher may reload on its first page when dark mode changes, so look on the next one too. */
    private fun findWidget(text: String): UiObject2 {
        device.wait(Until.findObject(By.text(text)), 2000)?.let { return it }
        val y = device.displayHeight / 2
        device.swipe(device.displayWidth * 9 / 10, y, device.displayWidth / 10, y, 12)
        return requireNotNull(device.wait(Until.findObject(By.text(text)), 4000)) { "widget is gone" }
    }

    /** The real thing: pin the widget, then tap notes on the emulator's home screen. */
    @Test fun f_homeScreen() {
        open(mode = Fx.Mode.AUTO)
        device.pressHome()
        open(mode = Fx.Mode.AUTO)
        val manager = AppWidgetManager.getInstance(app)
        val me = ComponentName(app, FxWidgetProvider::class.java)
        device.findObject(By.desc("Settings")).click()
        Thread.sleep(700)
        device.findObject(By.text("Add the widget to your home screen")).click()
        shot("h0-pin", 3000)
        val add = device.wait(Until.findObject(By.textContains("dd to home")), 5000)
            ?: device.findObject(By.textContains("dd automatically"))
        add?.click()
        Thread.sleep(2500)
        assertTrue("widget placed", manager.getAppWidgetIds(me).isNotEmpty())
        device.pressHome()
        FxWidgetProvider.updateAll(app)
        shot("h1-home", 2500)
        for (tap in listOf("Add 1,000 THB", "Add 500 THB", "Add 100 THB")) {
            device.findObject(By.desc(tap)).click()
            Thread.sleep(700)
        }
        shot("h2-counted", 1200)
        assertEquals(1600.0, Fx.count(app), 0.0)
        device.executeShellCommand("cmd uimode night yes")
        Thread.sleep(2500)
        findWidget("1,600 THB")
        shot("h3-home-night")
        device.executeShellCommand("cmd uimode night no")
        Thread.sleep(2500)
        findWidget("1,600 THB").click()
        device.wait(Until.hasObject(By.desc("Swap currencies").pkg(app.packageName).clazz("android.widget.ImageButton")), 5000)
        shot("h4-opened-from-widget", 2000)
    }
}
