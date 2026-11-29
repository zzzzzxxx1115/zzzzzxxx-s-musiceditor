package myzxapp.mp9;

/**
 * 还原说明（原始为 JADX 从 classes.dex 反编译出的寄存器式伪代码）：
 * 已将寄存器式伪代码改写为正常的 Java for-each 循环与链式调用，
 * Intent/PendingIntent 标志位保留原数值并附解码注释。
 */
public class App_LauncherWidgetProvider extends android.appwidget.AppWidgetProvider {

    public App_LauncherWidgetProvider() {
    }

    @Override // android.appwidget.AppWidgetProvider
    public void onUpdate(android.content.Context context,
                         android.appwidget.AppWidgetManager appWidgetManager,
                         int[] appWidgetIds) {
        for (int appWidgetId : appWidgetIds) {
            android.content.Intent intent = new android.content.Intent(context, myzxapp.mp9.MainActivity.class);
            // 335544320 = 0x14000000 = FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TOP
            intent.setFlags(335544320);
            // 201326592 = 0x0C000000 = FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE
            android.app.PendingIntent pendingIntent =
                    android.app.PendingIntent.getActivity(context, 0, intent, 201326592);
            android.widget.RemoteViews views = new android.widget.RemoteViews(
                    context.getPackageName(), myzxapp.mp9.R.layout.app_widget_layout);
            views.setOnClickPendingIntent(myzxapp.mp9.R.id.widget_icon, pendingIntent);
            appWidgetManager.updateAppWidget(appWidgetId, views);
        }
    }
}