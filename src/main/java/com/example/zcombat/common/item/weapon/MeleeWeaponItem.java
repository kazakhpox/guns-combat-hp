package com.example.zcombat.common.item.weapon;

/** Concrete melee weapon; all behaviour differences (knife / machete / axe / bat) come from JSON. */
public class MeleeWeaponItem extends AbstractMeleeWeapon {
    public MeleeWeaponItem(Properties properties) {
        super(properties);
    }
}
