package com.somevisuals.client.gui;

import com.somevisuals.client.module.Category;
import com.somevisuals.client.module.ModuleManager;

final class ClickGuiText {
    private ClickGuiText() {}

    static String text(String english, String russian) {
        return ModuleManager.CLICK_GUI.russian.get() ? russian : english;
    }

    static String category(Category category) {
        return text(category.title, switch (category) {
            case VISUALS -> "Визуалы";
            case HUD -> "Интерфейс";
            case UTILITIES -> "Утилиты";
        });
    }

    static String module(String name) {
        if (!ModuleManager.CLICK_GUI.russian.get()) return name;
        return switch (name) {
            case "Click GUI" -> "Меню модулей";
            case "HUD" -> "Интерфейс";
            case "Target HUD" -> "Карточка цели";
            case "Notifications" -> "Уведомления";
            case "Aspect Ratio" -> "Пропорции экрана";
            case "DamagePopups" -> "Цифры урона";
            case "EnemyPearlPrediction" -> "Траектория чужого пёрла";
            case "ExplosionRadius" -> "Радиус взрыва";
            case "BlockHighlight" -> "Подсветка блока";
            case "Motion Blur" -> "Размытие при повороте";
            case "World Customizer" -> "Настройки мира";
            case "China Hat" -> "Коническая шляпа";
            case "Crosshair" -> "Прицел";
            case "Custom Hand" -> "Настройка рук";
            case "Prediction" -> "Траектория броска";
            case "Full Bright" -> "Яркость мира";
            case "Hit Color" -> "Цвет урона";
            case "Custom Sounds" -> "Звук удара";
            case "Hitbox Customizer" -> "Контуры хитбоксов";
            case "Jump Circles" -> "Кольца прыжка";
            case "Particles" -> "Частицы";
            case "Render Tweaks" -> "Настройки вида";
            case "Scope Overlay" -> "Подзорная труба";
            case "Tracer Lines" -> "Следы снарядов";
            case "Item Overlay" -> "Подсказки предметов";
            case "Hand Chams" -> "Заливка рук";
            case "Skin Chams" -> "Заливка скина";
            case "Target ESP" -> "Метка цели";
            case "Low HP" -> "Края при низком HP";
            case "Kill Effect" -> "Эффект смерти";
            case "Totem Effect" -> "Эффект тотема";
            case "Totem Sound" -> "Звук тотема";
            case "Kill Sound" -> "Звук убийства";
            case "Trails" -> "Шлейф персонажа";
            case "Armor Color" -> "Цвет брони";
            case "Shift Tab" -> "Сортировка игроков";
            case "FreeLook" -> "Свободный обзор";
            case "AutoSprint" -> "Автоспринт";
            case "Zoom" -> "Приближение";
            case "NoHurtCam" -> "Тряска от урона";
            case "Streamer Mode" -> "Режим стримера";
            case "Item Pickup Logger" -> "Подбор предметов";
            case "Totem Bar" -> "Счётчик тотемов";
            case "Fast Exp" -> "Быстрый опыт";
            case "Tape Mouse" -> "Автокликер";
            default -> name;
        };
    }
}
