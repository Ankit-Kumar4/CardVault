package com.ankit.cardvault

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.TextView
import com.ankit.cardvault.data.Card
import com.ankit.cardvault.ui.MainActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Renders the screens to <tmp>/cardvault-screens so the layout can be eyeballed
 * without an emulator. Uses Robolectric's native graphics mode.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenshotTest {

    private val outputDir = File(System.getProperty("java.io.tmpdir"), "cardvault-screens")

    private fun shoot(name: String, activity: Activity) {
        draw(name, activity.window.decorView, 1080, 2200, 0xFF0A0F18.toInt())
    }

    private fun draw(name: String, view: View, width: Int, height: Int, bg: Int) {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, width, height)

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(bg)
        view.draw(canvas)

        outputDir.mkdirs()
        FileOutputStream(File(outputDir, "$name.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun `render main`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        // The biometric gate stops before render() under Robolectric; show the
        // real empty state so the screenshot reflects it.
        activity.findViewById<View>(R.id.empty).visibility = View.VISIBLE
        activity.findViewById<View>(R.id.collapsedArea).visibility = View.GONE
        activity.findViewById<TextView>(R.id.subtitle).text = "None saved"
        shoot("main", activity)
    }

    @Test
    @Config(sdk = [34], qualifiers = "night")
    fun `render main dark`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        activity.findViewById<View>(R.id.empty).visibility = View.VISIBLE
        activity.findViewById<View>(R.id.collapsedArea).visibility = View.GONE
        activity.findViewById<TextView>(R.id.subtitle).text = "None saved"
        shoot("main-dark", activity)
    }

    @Test
    fun `render add card with bank filled`() {
        val activity = Robolectric.buildActivity(
            com.ankit.cardvault.ui.AddCardActivity::class.java
        ).setup().get()

        activity.findViewById<EditText>(R.id.inputNumber).setText("6522940344738235")
        activity.findViewById<EditText>(R.id.inputBank).setText("State Bank of India")
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        shoot("add-bank", activity)
    }

    @Test
    fun `render add card`() {
        shoot(
            "add",
            Robolectric.buildActivity(com.ankit.cardvault.ui.AddCardActivity::class.java)
                .setup().get()
        )
    }

    @Test
    fun `render scan`() {
        shoot(
            "scan",
            Robolectric.buildActivity(com.ankit.cardvault.ui.ScanCardActivity::class.java)
                .setup().get()
        )
    }

    @Test
    fun `render main with a stack`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()

        val stack = activity.findViewById<com.ankit.cardvault.ui.CardStackView>(R.id.stack)
        stack.submit(
            listOf(
                Card(
                    bank = "HDFC Bank",
                    holderName = "Ankit Kumar",
                    number = "4242424242424242",
                    expiryMonth = 12,
                    expiryYear = 2029,
                    cvv = "123"
                ),
                Card(
                    bank = "State Bank of India",
                    holderName = "Ankit Kumar",
                    number = "6522940344738235",
                    expiryMonth = 3,
                    expiryYear = 2027,
                    cvv = "456"
                ),
                Card(
                    bank = "Kotak Mahindra Bank",
                    holderName = "Ankit Kumar",
                    number = "5555555555554444",
                    expiryMonth = 6,
                    expiryYear = 2030,
                    cvv = "789"
                )
            )
        )
        activity.findViewById<View>(R.id.collapsedArea).visibility = View.VISIBLE
        activity.findViewById<View>(R.id.empty).visibility = View.GONE
        activity.findViewById<TextView>(R.id.subtitle).text = "3 cards saved"

        shoot("main-stack", activity)
    }

    @Test
    fun `render the expanded list`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()

        val cards = listOf(
            Card(
                bank = "HDFC Bank",
                holderName = "Ankit Kumar",
                number = "4242424242424242",
                expiryMonth = 12,
                expiryYear = 2029,
                cvv = "123"
            ),
            Card(
                bank = "State Bank of India",
                holderName = "Ankit Kumar",
                number = "6522940344738235",
                expiryMonth = 3,
                expiryYear = 2027,
                cvv = "456"
            ),
            Card(
                bank = "Kotak Mahindra Bank",
                holderName = "Ankit Kumar",
                number = "5555555555554444",
                expiryMonth = 6,
                expiryYear = 2030,
                cvv = "789"
            )
        )

        activity.populateExpanded(cards)
        activity.findViewById<View>(R.id.empty).visibility = View.GONE
        activity.findViewById<View>(R.id.collapsedArea).visibility = View.GONE
        activity.findViewById<View>(R.id.expandedScroll).visibility = View.VISIBLE
        activity.findViewById<TextView>(R.id.subtitle).text = "3 cards saved"

        shoot("main-expanded", activity)
    }

    @Test
    fun `render the card stack`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()

        val stack = com.ankit.cardvault.ui.CardStackView(activity).apply {
            submit(
                listOf(
                    Card(
                        bank = "HDFC Bank",
                        holderName = "Ankit Kumar",
                        number = "4242424242424242",
                        expiryMonth = 12,
                        expiryYear = 2029,
                        cvv = "123"
                    ),
                    Card(
                        bank = "State Bank of India",
                        holderName = "Ankit Kumar",
                        number = "6522940344738235",
                        expiryMonth = 3,
                        expiryYear = 2027,
                        cvv = "456"
                    ),
                    Card(
                        bank = "Kotak Mahindra Bank",
                        holderName = "Ankit Kumar",
                        number = "5555555555554444",
                        expiryMonth = 6,
                        expiryYear = 2030,
                        cvv = "789"
                    )
                )
            )
        }

        draw("stack", stack, 1080, 820, 0xFFF6F4EF.toInt())
    }

    @Test
    fun `render card actions`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val actions = LayoutInflater.from(activity).inflate(R.layout.item_card_actions, null)
        draw("actions", actions, 520, 400, 0xFFF6F4EF.toInt())
    }

    @Test
    fun `render an autofill suggestion`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val item = LayoutInflater.from(activity).inflate(R.layout.autofill_dataset, null)

        item.findViewById<TextView>(R.id.dataset_title).text = "Visa •••• 4242"
        item.findViewById<TextView>(R.id.dataset_subtitle).text = "Fill into com.flipkart.android"

        draw("autofill", item, 1080, 200, 0xFFFFFFFF.toInt())
    }

    @Test
    fun `render a single card face`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val face = LayoutInflater.from(activity).inflate(R.layout.item_card_face, null)

        com.ankit.cardvault.ui.CardFaceBinder.bind(
            face,
            Card(
                bank = "HDFC Bank",
                holderName = "Ankit Kumar",
                number = "4242424242424242",
                expiryMonth = 12,
                expiryYear = 2029,
                cvv = "123"
            )
        )

        draw("row", face, 1000, 560, 0xFFF6F4EF.toInt())
    }
}
