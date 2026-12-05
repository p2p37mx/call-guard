package com.ali.callguard;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** زر بالشريط العلوي (السحب من فوق) للتشغيل والإطفاء بسرعة */
public class ToggleTile extends TileService {
    @Override
    public void onStartListening() { refresh(); }

    @Override
    public void onClick() {
        Store.setOn(this, !Store.isOn(this));
        refresh();
    }

    private void refresh() {
        Tile t = getQsTile();
        if (t == null) return;
        boolean on = Store.isOn(this);
        t.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setLabel(on ? "مشغول: شغّال" : "مشغول: طافي");
        t.updateTile();
    }
}
