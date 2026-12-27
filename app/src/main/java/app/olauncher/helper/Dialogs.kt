package app.olauncher.helper

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import androidx.core.graphics.ColorUtils
import android.view.Gravity
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.ListPopupWindow
import androidx.annotation.MenuRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import app.olauncher.R
import app.olauncher.data.Prefs
import app.olauncher.databinding.DialogBaseBinding

/**
 * Shows a popup menu hanging off the end edge of this view.
 * [configure] can add or tweak items before the menu is shown.
 */
fun View.showPopupMenu(
    @MenuRes menuRes: Int = 0,
    configure: (Menu) -> Unit = {},
    onItemClick: (MenuItem) -> Unit,
): PopupMenu {
    val popup = PopupMenu(context, this)
    if (menuRes != 0) popup.menuInflater.inflate(menuRes, popup.menu)
    configure(popup.menu)
    val spec = Prefs(context).textStyle(context)
    popup.menu.applyMenuTextColor(context.menuTextColor(spec))

    try {
        showAsListPopup(popup, spec, onItemClick)
    } catch (e: Exception) {
        e.printStackTrace()
        try {
            showFallbackPopup(popup, spec, onItemClick)
        } catch (e2: Exception) {
            e2.printStackTrace()
            popup.setOnMenuItemClickListener { item ->
                onItemClick(item)
                true
            }
            popup.show()
        }
    }
    return popup
}

private fun View.showAsListPopup(
    popup: PopupMenu,
    spec: app.olauncher.helper.TextStyleSpec,
    onItemClick: (MenuItem) -> Unit,
) {
    val context = this.context
    val titles = ArrayList<CharSequence>()
    for (index in 0 until popup.menu.size()) titles.add(popup.menu.getItem(index).title ?: "")
    val listView = android.widget.ListView(context)
    listView.adapter = android.widget.ArrayAdapter(context, android.R.layout.simple_list_item_1, titles)
    var popupWindow: android.widget.PopupWindow? = null
    listView.setOnItemClickListener { _, _, position, _ ->
        val item = popup.menu.getItem(position)
        if (item.isEnabled) {
            popupWindow?.dismiss()
            onItemClick(item)
        }
    }
    val metrics = resources.displayMetrics
    val density = metrics.density
    val textColor = context.menuTextColor(spec)
    val panel = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = 12 * density
        setColor(ColorUtils.setAlphaComponent(context.getColorFromAttr(R.attr.primaryShadeDarkColor), 0xF2))
        setStroke(density.toInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(textColor, 0xE6))
    }
    listView.setBackgroundDrawable(panel)
    listView.isScrollbarFadingEnabled = false
    listView.divider = null

    val itemHeight = context.listPreferredItemHeight()
    val contentHeight = popup.menu.size() * itemHeight + (16 * density).toInt()
    listView.measure(
        android.view.View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, android.view.View.MeasureSpec.AT_MOST),
        android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED),
    )
    val menuWidth = listView.measuredWidth
        .coerceAtLeast((180 * density).toInt())
        .coerceAtMost((metrics.widthPixels * 0.75f).toInt())
    // never trust the measured list height (can be 0); use the deterministic estimate
    val menuHeight = contentHeight

    val location = IntArray(2)
    getLocationOnScreen(location)
    val decor = (context as? android.app.Activity)?.window?.decorView ?: rootView
    val decorLoc = IntArray(2)
    decor.getLocationOnScreen(decorLoc)
    val bounds = (context.getSystemService(android.content.Context.WINDOW_SERVICE) as android.view.WindowManager)
        .currentWindowMetrics.bounds
    val visible = android.graphics.Rect(bounds)
    val left = bounds.left
    val right = bounds.right
    val top = bounds.top
    val bottom = bounds.bottom

    val placement = computePopupPlacement(
        anchorLeft = location[0], anchorTop = location[1],
        anchorWidth = width, anchorHeight = height,
        menuWidth = menuWidth, menuHeight = menuHeight,
        itemHeight = itemHeight, contentHeight = contentHeight,
        screenLeft = left, screenTop = top, screenRight = right, screenBottom = bottom,
    )

    popupWindow = android.widget.PopupWindow(listView, placement.width, placement.height, true)
    popupWindow.isOutsideTouchable = true
    popupWindow.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
    popupWindow.elevation = 8 * density
    // TOP|START offsets are unambiguous: from the window's top-left corner
    popupWindow.showAtLocation(
        this, android.view.Gravity.TOP or android.view.Gravity.START,
        placement.x - decorLoc[0], placement.y - decorLoc[1],
    )
    AppLog.log("PopupDebug", "x=${placement.x} y=${placement.y} w=${placement.width} h=${placement.height} vis=$visible decor=${decorLoc[0]},${decorLoc[1]} anchor=${location[0]},${location[1]} ${width}x${height} screen=${metrics.widthPixels}x${metrics.heightPixels}")
}

internal data class PopupPlacement(val x: Int, val y: Int, val width: Int, val height: Int, val openUp: Boolean)

/** Pure placement logic: keeps the menu fully inside the visible screen, opens upwards if that fits better. */
internal fun computePopupPlacement(
    anchorLeft: Int, anchorTop: Int, anchorWidth: Int, anchorHeight: Int,
    menuWidth: Int, menuHeight: Int, itemHeight: Int, contentHeight: Int,
    screenLeft: Int, screenTop: Int, screenRight: Int, screenBottom: Int,
): PopupPlacement {
    val spaceBelow = screenBottom - anchorTop - anchorHeight
    val spaceAbove = anchorTop - screenTop
    val openUp = contentHeight > spaceBelow && spaceAbove > spaceBelow
    val maxHeight = (if (openUp) spaceAbove else spaceBelow).coerceAtLeast(itemHeight)
    val clampedHeight = minOf(menuHeight, maxHeight)
    val anchorRight = anchorLeft + anchorWidth
    val x = when {
        anchorRight - menuWidth < screenLeft -> screenLeft
        anchorRight > screenRight -> screenRight - menuWidth
        else -> anchorRight - menuWidth
    }.coerceIn(screenLeft, (screenRight - menuWidth).coerceAtLeast(screenLeft))
    val y = when {
        openUp -> (anchorTop - clampedHeight).coerceAtLeast(screenTop)
        else -> (anchorTop + anchorHeight).coerceIn(screenTop, (screenBottom - clampedHeight).coerceAtLeast(screenTop))
    }
    // final safety clamp: never exceed the visible screen, with a small margin
    val margin = 8
    val maxH = (screenBottom - screenTop - 2 * margin).coerceAtLeast(itemHeight)
    val safeH = clampedHeight.coerceAtMost(maxH)
    val safeY = y.coerceIn(screenTop + margin, (screenBottom - margin - safeH).coerceAtLeast(screenTop + margin))
    return PopupPlacement(x, safeY, menuWidth.coerceAtMost(screenRight - screenLeft), safeH, openUp)
}

private fun View.showFallbackPopup(
    popup: PopupMenu,
    spec: app.olauncher.helper.TextStyleSpec,
    onItemClick: (MenuItem) -> Unit,
) {
    val context = this.context
    val titles = ArrayList<CharSequence>()
    for (index in 0 until popup.menu.size()) titles.add(popup.menu.getItem(index).title ?: "")
    val listView = android.widget.ListView(context)
    listView.adapter = android.widget.ArrayAdapter(context, android.R.layout.simple_list_item_1, titles)
    var popupWindow: android.widget.PopupWindow? = null
    listView.setOnItemClickListener { _, _, position, _ ->
        val item = popup.menu.getItem(position)
        if (item.isEnabled) {
            popupWindow?.dismiss()
            onItemClick(item)
        }
    }
    val metrics = resources.displayMetrics
    val itemHeight = context.listPreferredItemHeight()
    val contentHeight = popup.menu.size() * itemHeight + (16 * metrics.density).toInt()
    val width = (280 * metrics.density).toInt().coerceAtMost((metrics.widthPixels * 0.75f).toInt())
    val location = IntArray(2)
    getLocationOnScreen(location)
    val decor = (context as? android.app.Activity)?.window?.decorView ?: rootView
    val decorLoc = IntArray(2)
    decor.getLocationOnScreen(decorLoc)
    val bounds = (context.getSystemService(android.content.Context.WINDOW_SERVICE) as android.view.WindowManager)
        .currentWindowMetrics.bounds
    val visible = android.graphics.Rect(bounds)
    val placement = computePopupPlacement(
        anchorLeft = location[0], anchorTop = location[1],
        anchorWidth = width.coerceAtMost(this.width), anchorHeight = height,
        menuWidth = width, menuHeight = contentHeight,
        itemHeight = itemHeight, contentHeight = contentHeight,
        screenLeft = bounds.left,
        screenTop = bounds.top,
        screenRight = bounds.right,
        screenBottom = bounds.bottom,
    )
    popupWindow = android.widget.PopupWindow(listView, placement.width, placement.height, true)
    popupWindow.isOutsideTouchable = true
    popupWindow.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
    // TOP|START offsets are unambiguous: from the window's top-left corner
    popupWindow.showAtLocation(
        this, android.view.Gravity.TOP or android.view.Gravity.START,
        placement.x - decorLoc[0], placement.y - decorLoc[1],
    )
    AppLog.log("PopupDebug", "x=${placement.x} y=${placement.y} w=${placement.width} h=${placement.height} vis=$visible decor=${decorLoc[0]},${decorLoc[1]} anchor=${location[0]},${location[1]} ${width}x${height} screen=${metrics.widthPixels}x${metrics.heightPixels}")
}

private fun Context.listPreferredItemHeight(): Int {
    val value = android.util.TypedValue()
    val fallback = (48 * resources.displayMetrics.density).toInt()
    val cap = (120 * resources.displayMetrics.density).toInt()
    if (!theme.resolveAttribute(android.R.attr.listPreferredItemHeight, value, true)) return fallback
    return when {
        value.resourceId != 0 -> try {
            resources.getDimensionPixelSize(value.resourceId).coerceAtMost(cap)
        } catch (e: Exception) {
            fallback
        }
        value.type == android.util.TypedValue.TYPE_DIMENSION ->
            value.getDimension(resources.displayMetrics).toInt().coerceAtMost(cap)
        else -> fallback
    }.coerceAtMost(cap)
}

private fun ListPopupWindow.showPermanentScrollBar() = try {
    val field = ListPopupWindow::class.java.getDeclaredField("mDropDownList")
    field.isAccessible = true
    (field.get(this) as? android.widget.ListView)?.isScrollbarFadingEnabled = false
} catch (ignored: Exception) {
}

/**
 * App dialog: shows without bringing back a hidden status bar, and blurs the
 * screen behind it on Android 12+, fading blur and dialog out together on dismiss.
 */
class OlDialog(context: Context) : AlertDialog(context) {

    private var blur: WindowBlur? = null
    var isDismissing: Boolean = false
        private set

    fun showRespectingStatusBar() {
        isDismissing = false
        val window = window
        if (window == null || Prefs(context).showStatusBar) {
            show()
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            show()
            window.hideStatusBar()
            window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        }
        blur = window?.let { WindowBlur(it).apply { fadeIn() } }
    }

    override fun dismiss() {
        isDismissing = true
        val blur = blur ?: return super.dismiss()
        this.blur = null
        blur.fadeOut { super.dismiss() }
    }
}

/**
 * Builds a dialog using the app's own layout: a title row with a close icon,
 * an optional [message] or custom [content], and a text [action] at the end.
 * [content] receives the container so the inflated view keeps its XML margins.
 */
fun Context.createDialog(
    @StringRes title: Int,
    @StringRes action: Int,
    @StringRes message: Int = 0,
    messageText: CharSequence? = null,
    @StringRes neutral: Int = 0,
    onNeutral: () -> Unit = {},
    onAction: () -> Unit = {},
    @StringRes secondaryAction: Int = 0,
    onSecondaryAction: () -> Unit = {},
    iconActions: Boolean = false,
    content: ((ViewGroup) -> View)? = null,
): OlDialog {
    val dialog = OlDialog(this)
    val binding = DialogBaseBinding.inflate(LayoutInflater.from(dialog.context))
    binding.tvTitle.setText(title)
    binding.tvAction.setText(action)
    if (messageText != null) {
        binding.tvMessage.text = messageText
        binding.tvMessage.isVisible = true
    } else if (message != 0) {
        binding.tvMessage.setText(message)
        binding.tvMessage.isVisible = true
    }
    if (neutral != 0) {
        binding.tvNeutral.setText(neutral)
        binding.tvNeutral.isVisible = !iconActions
        binding.ivNeutralIcon.isVisible = iconActions
        binding.ivNeutralIcon.contentDescription = getString(neutral)
    }
    if (secondaryAction != 0) {
        binding.tvSecondaryAction.setText(secondaryAction)
        binding.tvSecondaryAction.isVisible = !iconActions
        binding.ivSecondaryActionIcon.isVisible = iconActions
        binding.ivSecondaryActionIcon.contentDescription = getString(secondaryAction)
    }
    if (iconActions) {
        binding.tvAction.isVisible = false
        binding.ivActionIcon.isVisible = true
        binding.ivActionIcon.contentDescription = getString(action)
    }
    content?.let {
        binding.contentContainer.addView(it(binding.contentContainer))
        binding.contentContainer.isVisible = true
    }
    dialog.setView(binding.root)
    val spec = Prefs(this).textStyle(this)
    binding.root.applyTextStyleRecursively(spec)
    dialog.setOnShowListener {
        val inset = (20 * resources.displayMetrics.density).toInt()
        dialog.window?.setBackgroundDrawable(InsetDrawable(menuPanel(spec), inset))
        dialog.window?.decorView?.post {
            val maxHeight = (resources.displayMetrics.heightPixels * 0.85f).toInt()
            val current = dialog.window?.decorView?.height ?: 0
            if (current > maxHeight) {
                binding.root.layoutParams?.let { lp ->
                    lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                    lp.height = maxHeight
                }
                dialog.window?.setLayout(WindowManager.LayoutParams.WRAP_CONTENT, maxHeight)
            }
        }
    }
    binding.ivClose.imageTintList = android.content.res.ColorStateList.valueOf(menuTextColor(spec))
    val actionTint = android.content.res.ColorStateList.valueOf(menuTextColor(spec))
    binding.ivNeutralIcon.imageTintList = actionTint
    binding.ivSecondaryActionIcon.imageTintList = actionTint
    binding.ivActionIcon.imageTintList = actionTint
    binding.ivClose.setOnClickListener { dialog.dismiss() }
    val neutralListener = View.OnClickListener {
        onNeutral()
        dialog.dismiss()
    }
    val secondaryListener = View.OnClickListener {
        onSecondaryAction()
        dialog.dismiss()
    }
    val actionListener = View.OnClickListener {
        onAction()
        dialog.dismiss()
    }
    binding.tvNeutral.setOnClickListener(neutralListener)
    binding.ivNeutralIcon.setOnClickListener(neutralListener)
    binding.tvSecondaryAction.setOnClickListener(secondaryListener)
    binding.ivSecondaryActionIcon.setOnClickListener(secondaryListener)
    binding.tvAction.setOnClickListener(actionListener)
    binding.ivActionIcon.setOnClickListener(actionListener)
    return dialog
}

/** Title with a close icon, a message and a single action. */
fun Context.showMessageDialog(
    @StringRes title: Int,
    @StringRes message: Int,
    @StringRes action: Int,
    onAction: () -> Unit,
): OlDialog {
    val dialog = createDialog(title, action, message = message, onAction = onAction)
    dialog.showRespectingStatusBar()
    return dialog
}

fun Fragment.showGroupNameDialog(
    initialName: String = "",
    @StringRes title: Int = R.string.group_create_title,
    @StringRes action: Int = R.string.group_create_action,
    @StringRes hint: Int = R.string.group_name_hint,
    onConfirm: (String) -> Unit,
) {
    var input: EditText? = null
    val dialog = requireContext().createDialog(
        title = title,
        action = action,
        content = { container ->
            val view = layoutInflater.inflate(R.layout.dialog_group_name, container, false)
            input = view.findViewById<EditText>(R.id.groupNameInput).apply {
                setHint(hint)
                setText(initialName)
                setSelection(initialName.length)
            }
            view
        },
        onAction = {
            val label = input?.text?.toString()?.trim().orEmpty()
            if (label.isEmpty()) requireContext().showToast(R.string.group_name_required)
            else onConfirm(label)
        },
    )
    dialog.showRespectingStatusBar()
    input?.showKeyboard()
}
