package app.olauncher.extras.labels

import android.content.Context
import android.os.UserHandle
import android.os.UserManager
import androidx.lifecycle.MutableLiveData
import app.olauncher.data.AppModel
import app.olauncher.extras.InternalEntries
import java.util.concurrent.ConcurrentHashMap

/**
 * Glue between labels and upstream's app list: which apps a chip or a `#` search shows.
 * Labels only filter the list; apps stay where they are (unlike folders).
 */
object Labels {

    /** Bumped when labels change, so the chip row and the list refresh. */
    val changes = MutableLiveData(0)

    /** The chip that's on (a label id), or null for All. Cleared each time the app list opens. */
    @Volatile var selected: String? = null

    fun notifyChanged() = changes.postValue((changes.value ?: 0) + 1)

    private val serials = ConcurrentHashMap<UserHandle, Long>()

    /** A profile's serial number: asked once per profile (the list filters on a background thread). */
    fun serialOf(context: Context, user: UserHandle): Long = serials.getOrPut(user) {
        (context.getSystemService(Context.USER_SERVICE) as UserManager).getSerialNumberForUser(user)
    }

    fun labelAppOf(context: Context, app: AppModel): LabelApp = LabelApp(app.appPackage, serialOf(context, app.user))

    /** Only real apps get labels: not folders, shortcuts, Widgets › or the Private Space header. */
    fun canLabel(app: AppModel) = app is AppModel.App && app.appPackage.isNotEmpty() && !InternalEntries.isInternal(app.appPackage)

    /**
     * What the list shows for [query] and the selected chip: null keeps everything (upstream's own
     * search decides), otherwise only apps whose key is in the set. A `#` search wins over the chip.
     */
    fun visibleKeys(context: Context, query: CharSequence?): Set<String>? {
        val labels = LabelStore(context).all()
        LabelMatch.keysFor(labels, query)?.let { return it }
        val chip = selected ?: return null
        return labels.firstOrNull { it.id == chip }?.keys ?: null.also { selected = null }
    }

    /** The app list's filter for [query] and the selected chip, or null to keep every app. */
    fun filterFor(context: Context, query: CharSequence?): ((AppModel) -> Boolean)? {
        val keys = visibleKeys(context, query) ?: return null
        return { app -> canLabel(app) && labelAppOf(context, app).key in keys }
    }
}
