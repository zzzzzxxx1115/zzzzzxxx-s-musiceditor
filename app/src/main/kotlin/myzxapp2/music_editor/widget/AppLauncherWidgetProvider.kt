package myzxapp2.music_editor.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import myzxapp2.music_editor.MainActivity
import myzxapp2.music_editor.R

/**
 * 桌面启动器小部件。
 *
 * 行为：在桌面添加后显示应用图标，点击直接启动 [MainActivity]。
 * 布局见 res/layout/app_widget_layout.xml，声明见 res/xml/app_widget_info.xml
 * 与 Manifest 中的 <receiver>。
 *
 * 说明：参考实现里还有「长按小部件选自定义图标」的 WidgetSelectActivity，
 * 本项目未引入该页面，故只保留"启动应用"这一核心能力。
 */
class AppLauncherWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        // 可能有多个小部件实例，逐个刷新
        for (appWidgetId in appWidgetIds) {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            // Android 12+（minSdk 31）要求显式指定可变性，这里用不可变
            val pending = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val views = RemoteViews(context.packageName, R.layout.app_widget_layout).apply {
                setOnClickPendingIntent(R.id.widget_icon, pending)
            }
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
