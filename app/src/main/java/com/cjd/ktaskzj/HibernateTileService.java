package com.cjd.ktaskzj;

import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * Quick Settings tile: hibernates the marked apps, Safe list
 * always respected. Root/Shizuku run right from the tile;
 * No root (or no way in yet) opens K-Task, because that mode
 * needs the screen on and unlocked — the tile says so.
 */
public class HibernateTileService extends TileService {

    @Override
    public void onStartListening() {
        super.onStartListening();
        refreshTile();
    }

    private void refreshTile() {
        Tile tile = getQsTile();
        if (tile == null) return;
        int marked = AppState.marked(this).size();
        tile.setLabel("Hibernate marked");
        tile.setIcon(Icon.createWithResource(this, R.drawable.ic_stat_sleep));
        tile.setState(marked > 0 ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        if (Build.VERSION.SDK_INT >= 29) {
            String mode = PrivAccess.mode(this);
            tile.setSubtitle(marked == 0 ? "No apps marked"
                    : PrivAccess.MODE_NOROOT.equals(mode)
                            ? marked + " marked · opens K-Task"
                            : marked + " marked · Safe skipped");
        }
        tile.updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        String mode = PrivAccess.mode(this);
        if (!PrivAccess.isPrivileged(mode)) {
            // No root needs the unlocked screen + Settings trip;
            // no way in needs setup. Open the app to do it honestly.
            Intent open = new Intent(this, MainActivity.class);
            open.putExtra(MainActivity.EXTRA_QS_HIBERNATE, true);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            if (Build.VERSION.SDK_INT >= 34) {
                PendingIntent pi = PendingIntent.getActivity(this, 74, open,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                startActivityAndCollapse(pi);
            } else {
                startActivityAndCollapse(open);
            }
            return;
        }
        Tile tile = getQsTile();
        if (tile != null) {
            tile.setState(Tile.STATE_ACTIVE);
            if (Build.VERSION.SDK_INT >= 29) tile.setSubtitle("Hibernating…");
            tile.updateTile();
        }
        Thread t = new Thread(() -> {
            MarkedHibernate.Result r = MarkedHibernate.run(this);
            AppState.recordLastSchedule(this, "Quick Settings: " + r.summary);
            MarkedHibernate.notifyResult(this, "Hibernate marked", r.summary);
            new Handler(Looper.getMainLooper()).post(this::refreshTile);
        }, "ktaskzj-qs-tile");
        t.setDaemon(true);
        t.start();
    }
}
