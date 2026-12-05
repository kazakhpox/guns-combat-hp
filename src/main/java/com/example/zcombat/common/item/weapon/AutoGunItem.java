package com.example.zcombat.common.item.weapon;

/** Fully automatic weapon (M4A4, AK-47, M249): fires while the trigger is held. */
public class AutoGunItem extends AbstractGunItem {
    public AutoGunItem(Properties properties) {
        super(properties);
    }

    @Override
    public boolean isAutomatic() {
        return true;
    }
}
