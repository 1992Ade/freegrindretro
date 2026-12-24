package app.freegrindretro

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

/** The app's icon on the home screen, among the same discreet ones as on the iPhone
 *  (from Open Grind). Each one is an alias of the first screen in the manifest; on
 *  Android the name under the icon changes too. */
object AppIcons {
	/** alias in the manifest, name; the first is the original. */
	val all = listOf("MainActivity" to "Free Grind Retro", "IconDiscreet" to "Discreet") + listOf("open-back-door" to "Open Back Door", "navigaitor" to "Navigaitor",
		"papizza" to "papizza", "hook-app" to "Hook App", "bus-sy" to "Bus.sy", "food-amarelo" to "Food Amarelo", "kvirchat" to "KVirChat", "vibrogym" to "VibroGym", "taps24" to "Taps24",
		"sosim-settings" to "soSim settings", "cogsoccer" to "CogSoccer", "cornball" to "Cornball", "peaches-online" to "Peaches Online", "myeggplants" to "MyEggplants",
		"picdictionary" to "PicDictionary", "hayman" to "HayMan", "pasact" to "PASACT", "blow-today" to "Blow Today", "greener" to "Greener", "catfishers" to "CatFishers",
		"bible" to "Bible", "grindle" to "grindle").map { (k, n) -> "Icon_" + k.replace('-', '_') to n }

	fun picture(ctx: Context, alias: String) = when (alias) {
		"MainActivity" -> ctx.resources.getIdentifier("ic_launcher", "mipmap", ctx.packageName)
		"IconDiscreet" -> ctx.resources.getIdentifier("disguise_discreet", "drawable", ctx.packageName)
		else -> ctx.resources.getIdentifier("disguise_" + alias.removePrefix("Icon_"), "drawable", ctx.packageName)
	}

	private fun component(ctx: Context, alias: String) = ComponentName(ctx.packageName, "app.freegrindretro.$alias")

	fun current(ctx: Context): String {
		val pm = ctx.packageManager
		return all.drop(1).firstOrNull { pm.getComponentEnabledSetting(component(ctx, it.first)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED }?.first ?: all[0].first
	}

	fun currentName(ctx: Context) = current(ctx).let { c -> L(all.first { it.first == c }.second) }

	/** The new one first, then the others off: there is always one way into the app. */
	fun use(ctx: Context, alias: String) {
		val pm = ctx.packageManager
		pm.setComponentEnabledSetting(component(ctx, alias), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
		for ((a, _) in all) if (a != alias) pm.setComponentEnabledSetting(component(ctx, a),
			if (a == "MainActivity") PackageManager.COMPONENT_ENABLED_STATE_DISABLED else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP)
	}
}

class AppIconActivity : Screen() {
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		bar(L("App icon"))
		root.addView(label(L("The name under the icon changes too. The home screen can take a few seconds to show it."), 13f, T.muted).justified().apply { setPadding(dp(16), dp(12), dp(16), dp(8)) })
		val grid = RecyclerView(this)
		grid.layoutManager = GridLayoutManager(this, 4)
		grid.setPadding(dp(12), 0, dp(12), dp(16))
		grid.clipToPadding = false
		grid.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
			private var now = AppIcons.current(this@AppIconActivity)
			override fun getItemCount() = AppIcons.all.size
			override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
				val box = LinearLayout(parent.context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; layoutParams = RecyclerView.LayoutParams(MATCH, dp(108)) }
				box.addView(ImageView(parent.context).apply { scaleType = ImageView.ScaleType.CENTER_CROP; clipRounded(dp(14).toFloat(), T.surface2) }, LinearLayout.LayoutParams(dp(60), dp(60)).apply { topMargin = dp(4) })
				box.addView(label("", 11f, T.muted).apply { gravity = Gravity.CENTER; maxLines = 2 }, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(4) })
				return object : RecyclerView.ViewHolder(box) {}
			}
			override fun onBindViewHolder(h: RecyclerView.ViewHolder, position: Int) {
				val (alias, name) = AppIcons.all[position]
				val box = h.itemView as LinearLayout
				val iv = box.getChildAt(0) as ImageView
				val on = alias == now
				iv.setImageResource(AppIcons.picture(this@AppIconActivity, alias))
				val p = if (on) dp(3) else 0
				iv.setPadding(p, p, p, p)
				iv.background = rounded(if (on) T.accent else T.surface2, dp(14).toFloat())
				(box.getChildAt(1) as TextView).apply { text = L(name); setTextColor(if (on) T.accent else T.muted) }
				box.setOnClickListener {
					try { AppIcons.use(this@AppIconActivity, alias); now = alias; notifyDataSetChanged() } catch (e: Exception) { alert(L("Icon not changed"), e.message) }
				}
			}
		}
		root.addView(grid, LinearLayout.LayoutParams(MATCH, 0, 1f))
	}
}
