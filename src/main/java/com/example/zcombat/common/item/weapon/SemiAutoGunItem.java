package com.example.zcombat.common.item.weapon;

/** Semi-automatic weapon (Glock, Desert Eagle): one shot per trigger pull. */
public class SemiAutoGunItem extends AbstractGunItem {
    public SemiAutoGunItem(Properties properties) {
        super(properties);
    }

    @Override
    public boolean isAutomatic() {
        return false;
    }
}
