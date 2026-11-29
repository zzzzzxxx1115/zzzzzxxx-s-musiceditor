package myzxapp.mp9;

/**
 * 还原说明（原始为 JADX 从 classes.dex 反编译出的寄存器式伪代码）：
 * 1. 此处仅保留原始文件中可见的完整逻辑，已改写为正常 Java 写法；
 * 2. 常量以字面量形式保留并附注释，便于对照原始字节码数值。
 */
public class AudioExtractTileService extends android.service.quicksettings.TileService {

    public AudioExtractTileService() {
    }

    private void refreshTile() {
        android.service.quicksettings.Tile tile = getQsTile();
        if (tile != null) {
            tile.setState(1 /* STATE_INACTIVE */);
            tile.updateTile();
        }
    }

    @Override // android.service.quicksettings.TileService
    public void onClick() {
        super.onClick();
        android.content.Intent intent = new android.content.Intent(this, myzxapp.mp9.MainActivity.class);
        // 335544320 = 0x14000000 = FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TOP
        intent.addFlags(335544320);
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            // 201326592 = 0x0C000000 = FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE
            android.app.PendingIntent pendingIntent =
                    android.app.PendingIntent.getActivity(this, 0, intent, 201326592);
            startActivityAndCollapse(pendingIntent);
        } else {
            startActivityAndCollapse(intent);
        }
    }

    @Override // android.service.quicksettings.TileService
    public void onStartListening() {
        super.onStartListening();
        refreshTile();
    }
}