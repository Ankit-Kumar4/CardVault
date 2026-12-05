package com.ankit.cardvault.ui

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewTreeObserver
import android.view.animation.PathInterpolator
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import com.ankit.cardvault.R
import com.ankit.cardvault.autofill.AutofillDiagnostics
import com.ankit.cardvault.autofill.CardAutofillService
import com.ankit.cardvault.data.Card
import com.ankit.cardvault.data.CardRepository

class MainActivity : AppCompatActivity() {

    private lateinit var repo: CardRepository
    private lateinit var stack: CardStackView
    private lateinit var collapsedArea: View
    private lateinit var expandedScroll: SwipeDownScrollView
    private lateinit var expandedList: LinearLayout
    private lateinit var empty: View
    private lateinit var banner: TextView
    private lateinit var expandButton: TextView
    private lateinit var subtitle: TextView

    private var unlocked = false
    private var expanded = false
    private val rows = mutableListOf<SwipeCardView>()

    /** Material standard easing, so the motion feels native rather than canned. */
    private val standardEasing = PathInterpolator(0.4f, 0f, 0.2f, 1f)
    private val accelerateEasing = PathInterpolator(0.4f, 0f, 1f, 1f)

    private val addCardLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        repo = CardRepository.get(this)

        stack = findViewById(R.id.stack)
        stack.onCardClick = { card ->
            if (card.id == stack.frontCard?.id) expand() else stack.rotateTo(card)
        }
        stack.onSwipeUp = { expand() }

        collapsedArea = findViewById(R.id.collapsedArea)
        expandedScroll = findViewById(R.id.expandedScroll)
        expandedScroll.onSwipeDown = { collapse() }
        expandedList = findViewById(R.id.expandedList)
        empty = findViewById(R.id.empty)
        banner = findViewById(R.id.banner)
        subtitle = findViewById(R.id.subtitle)

        banner.setOnClickListener { openAutofillSettings() }
        expandButton = findViewById(R.id.expandButton)
        expandButton.setOnClickListener { expand() }
        findViewById<View>(R.id.collapseButton).setOnClickListener { collapse() }

        findViewById<View>(R.id.addButton).setOnClickListener {
            addCardLauncher.launch(Intent(this, AddCardActivity::class.java))
        }
        findViewById<ImageButton>(R.id.overflow).setOnClickListener { showMenu(it) }
        findViewById<ImageButton>(R.id.themeToggle).setOnClickListener {
            ThemeMode.toggle(this)
        }

        if (savedInstanceState != null) {
            onUnlocked()
        } else {
            unlockGate()
        }
    }

    override fun onResume() {
        super.onResume()
        if (unlocked) render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("unlocked", unlocked)
    }

    // ------------------------------------------------------------------ menu

    private fun showMenu(anchor: View) {
        PopupMenu(this, anchor).apply {
            menuInflater.inflate(R.menu.main_menu, menu)
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    R.id.action_autofill -> openAutofillSettings()
                    R.id.action_diagnostics -> showDiagnostics()
                    R.id.action_wipe -> confirmWipe()
                    else -> return@setOnMenuItemClickListener false
                }
                true
            }
        }.show()
    }

    // ------------------------------------------------------------------ lock

    private fun unlockGate() {
        val manager = BiometricManager.from(this)
        val allowed = if (Build.VERSION.SDK_INT >= 30) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        }

        if (manager.canAuthenticate(allowed) != BiometricManager.BIOMETRIC_SUCCESS) {
            onUnlocked()
            return
        }

        collapsedArea.visibility = View.GONE
        expandedScroll.visibility = View.GONE
        empty.visibility = View.GONE

        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult
                ) = onUnlocked()

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                        errorCode == BiometricPrompt.ERROR_CANCELED
                    ) {
                        finish()
                    } else {
                        onUnlocked()
                    }
                }
            }
        )

        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.unlock_title))
            .setSubtitle(getString(R.string.unlock_subtitle))
        if (Build.VERSION.SDK_INT >= 30) {
            info.setAllowedAuthenticators(allowed)
        } else {
            info.setNegativeButtonText(getString(R.string.close))
        }

        try {
            prompt.authenticate(info.build())
        } catch (t: Throwable) {
            onUnlocked()
        }
    }

    private fun onUnlocked() {
        unlocked = true
        render()
    }

    // ------------------------------------------------------------------ deck

    private fun render() {
        val cards = repo.all()
        stack.submit(cards)
        populateExpanded(cards)

        expanded = false
        collapsedArea.alpha = 1f
        expandedScroll.alpha = 1f
        empty.visibility = if (cards.isEmpty()) View.VISIBLE else View.GONE
        collapsedArea.visibility = if (cards.isEmpty()) View.GONE else View.VISIBLE
        expandedScroll.visibility = View.GONE

        subtitle.text = when (cards.size) {
            0 -> getString(R.string.cards_none)
            1 -> getString(R.string.cards_one)
            else -> getString(R.string.cards_many, cards.size)
        }

        when {
            repo.loadError != null -> {
                banner.visibility = View.VISIBLE
                banner.text = getString(R.string.vault_unreadable)
            }
            !ourServiceEnabled() -> {
                banner.visibility = View.VISIBLE
                banner.text = getString(R.string.autofill_off)
            }
            else -> banner.visibility = View.GONE
        }
    }

    /** Builds the expanded column of full cards, below the "All cards" header. */
    internal fun populateExpanded(cards: List<Card>) {
        while (expandedList.childCount > 1) {
            expandedList.removeViewAt(1)
        }
        rows.clear()

        val density = resources.displayMetrics.density
        val width = resources.displayMetrics.widthPixels - (40 * density).toInt()
        val height = (width * 0.58f).toInt()

        for (card in cards) {
            val row = SwipeCardView(this)
            row.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                height
            ).apply {
                bottomMargin = (14 * density).toInt()
            }

            val face = layoutInflater.inflate(R.layout.item_card_face, row, false)
            CardFaceBinder.bind(face, card)
            row.setFace(face)

            // A tap must not open the editor any more — the only way to edit or
            // delete is to swipe the row left. Still clickable so it consumes
            // the touch and the list keeps scrolling normally.
            face.isClickable = true
            face.isFocusable = true

            row.onEdit = { startActivity(AddCardActivity.editIntent(this, card.id)) }
            row.onDelete = { confirmDelete(card) }
            row.onOpen = { opened ->
                rows.filter { it !== opened }.forEach { it.close() }
            }

            rows.add(row)
            expandedList.addView(row)
        }
    }

    private fun expand() {
        if (expanded || stack.count() == 0) return
        expanded = true
        rows.forEach { it.close() }

        // The deck starts complete; the pill gets out of the way.
        for (i in 0 until stack.count()) stack.setDeckCardVisible(i, true)
        expandButton.animate().alpha(0f).setDuration(120).start()

        expandedScroll.scrollTo(0, 0)
        expandedScroll.visibility = View.VISIBLE

        // onPreDraw runs after layout but *before* the frame is drawn, so the
        // cards never flash in their final positions for one frame.
        val observer = expandedScroll.viewTreeObserver
        observer.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (observer.isAlive) observer.removeOnPreDrawListener(this)
                playDeckOut()
                return true
            }
        })
    }

    /**
     * Every card starts where it actually sits in the deck and lifts into its
     * slot. The deck hides that card the instant it starts moving, so the stack
     * visibly thins as the cards are pulled out.
     */
    private fun playDeckOut() {
        if (!expanded) return

        // Hand over in a single frame: the list copies are already sitting in
        // the deck slots, so hiding the deck itself changes nothing on screen —
        // and leaves no card behind in the stack.
        for (i in 0 until stack.count()) stack.setDeckCardVisible(i, false)

        expandButton.animate()
            .alpha(0f)
            .setDuration(110)
            .withEndAction {
                // Only retire the deck if we are still expanded; a fast
                // collapse must leave it on screen.
                if (expanded) collapsedArea.visibility = View.GONE
                expandButton.alpha = 1f
            }
            .start()

        val faces = expandedRows()
        val duration = 380L
        val stagger = 28L

        expandedList.getChildAt(0)?.apply {
            alpha = 0f
            animate().alpha(1f).setStartDelay(140).setDuration(200).start()
        }

        faces.forEachIndexed { index, face ->
            val top = IntArray(2).also { face.getLocationInWindow(it) }[1]
            val centre = top + face.height / 2f
            val scale = stack.deckScale(index)

            face.animate().cancel()
            face.translationY = stack.deckCentreY(index) - centre
            face.scaleX = scale
            face.scaleY = scale
            face.alpha = 1f

            face.animate()
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setStartDelay(index * stagger)
                .setDuration(duration)
                .setInterpolator(standardEasing)
                .start()
        }
    }

    private fun collapse() {
        if (!expanded) return
        expanded = false
        rows.forEach { it.close() }

        val faces = expandedRows()
        if (faces.isEmpty()) {
            finishCollapse()
            return
        }

        // The deck comes back empty and fills up as the cards land.
        expandButton.animate().cancel()
        collapsedArea.visibility = View.VISIBLE
        for (i in 0 until stack.count()) stack.setDeckCardVisible(i, false)
        expandButton.alpha = 0f

        val duration = 320L
        val stagger = 28L
        val count = faces.size

        expandedList.getChildAt(0)?.animate()?.alpha(0f)?.setDuration(120)?.start()

        faces.forEachIndexed { index, face ->
            val top = IntArray(2).also { face.getLocationInWindow(it) }[1]
            val centre = top + face.height / 2f

            face.animate().cancel()
            face.alpha = 1f
            face.animate()
                .translationY(stack.deckCentreY(index) - centre)
                .scaleX(stack.deckScale(index))
                .scaleY(stack.deckScale(index))
                .setStartDelay((count - 1 - index) * stagger)
                .setDuration(duration)
                .setInterpolator(accelerateEasing)
                .withEndAction {
                    stack.setDeckCardVisible(index, true)
                    if (index == 0) finishCollapse()
                }
                .start()
        }
    }

    private fun finishCollapse() {
        if (expanded) return

        expandedScroll.visibility = View.GONE
        expandedRows().forEach {
            it.animate().cancel()
            it.translationY = 0f
            it.scaleX = 1f
            it.scaleY = 1f
            it.alpha = 1f
        }
        expandedList.getChildAt(0)?.alpha = 1f

        for (i in 0 until stack.count()) stack.setDeckCardVisible(i, true)
        expandButton.animate().alpha(1f).setDuration(160).start()
    }

    private fun expandedRows(): List<View> =
        (1 until expandedList.childCount).map { expandedList.getChildAt(it) }

    // --------------------------------------------------------------- actions

    private fun ourServiceEnabled(): Boolean {
        val setting = Settings.Secure.getString(contentResolver, "autofill_service") ?: return false
        val component = ComponentName.unflattenFromString(setting) ?: return false
        return component.packageName == packageName &&
            component.className.contains(CardAutofillService::class.java.simpleName)
    }

    private fun openAutofillSettings() {
        try {
            startActivity(
                Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse("package:$packageName"))
            )
        } catch (t: Throwable) {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (ignored: Throwable) {
                // Nothing we can do on this ROM.
            }
        }
    }

    private fun showDiagnostics() {
        val enabled = ourServiceEnabled()
        val stored = repo.all().size
        val text = buildString {
            append(if (enabled) "Autofill service: ENABLED" else "Autofill service: NOT ENABLED")
            append("\nCards stored: ").append(stored)
            append("\n\n")
            append(AutofillDiagnostics.dump())
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.diagnostics_title)
            .setMessage(text)
            .setPositiveButton(android.R.string.ok, null)
            .setNeutralButton(R.string.diagnostics_clear) { _, _ ->
                AutofillDiagnostics.clear()
            }
            .show()
    }

    private fun confirmDelete(card: Card) {
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_card_title)
            .setMessage(getString(R.string.delete_card_message, card.displayName()))
            .setPositiveButton(R.string.delete) { _, _ ->
                repo.delete(card.id)
                render()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmWipe() {
        if (repo.all().isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle(R.string.wipe_title)
            .setMessage(R.string.wipe_message)
            .setPositiveButton(R.string.delete) { _, _ ->
                repo.all().forEach { repo.delete(it.id) }
                render()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
