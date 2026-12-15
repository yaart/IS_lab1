package com.example.islab1.imports;

import com.example.islab1.entity.Mood;
import com.example.islab1.entity.WeaponType;

public record ImportPreviewRow(
        int row,
        String name,
        float x,
        float y,
        boolean realHero,
        boolean hasToothpick,
        String carName,
        Mood mood,
        float impactSpeed,
        WeaponType weaponType
) {
}
