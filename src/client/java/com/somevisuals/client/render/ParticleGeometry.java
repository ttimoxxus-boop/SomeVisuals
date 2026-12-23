package com.somevisuals.client.render;

import com.somevisuals.client.util.Colors;
import net.minecraft.util.math.Vec3d;

final class ParticleGeometry {
    private ParticleGeometry() {}

    static void draw(WorldDecor batch, Vec3d center, double size, String shape, int color, double spin) {
        if (size < .001 || (color >>> 24) == 0) return;
        int light = Colors.lerp(color, color | 0xFFFFFF, .65f);
        Vec3d right = batch.right().multiply(Math.cos(spin)).add(batch.up().multiply(Math.sin(spin)));
        Vec3d up = batch.up().multiply(Math.cos(spin)).subtract(batch.right().multiply(Math.sin(spin)));
        switch (shape) {
            case "Пульс" -> {
                for (int i = 0; i < 16; i++) {
                    double a = i * Math.TAU / 16, b = (i + 1) * Math.TAU / 16;
                    batch.quad(at(center, right, up, a, size), at(center, right, up, b, size),
                            at(center, right, up, b, size * .72), at(center, right, up, a, size * .72), color);
                }
                batch.particle(center, size * .32, "Светлячок", light);
            }
            case "Лепестки", "Северные искры" -> {
                boolean petals = shape.equals("Лепестки");
                int count = petals ? 3 : 4;
                for (int i = 0; i < count; i++) {
                    double a = i * Math.TAU / count;
                    double length = size * (petals || i % 2 == 0 ? 1 : .65);
                    batch.quad(center, at(center, right, up, a - (petals ? .49 : .24), length * .42),
                            at(center, right, up, a, length), at(center, right, up, a + .24, length * .42), i == 0 ? light : color);
                }
            }
            case "Лунные серпы", "Орбиты" -> {
                boolean moon = shape.equals("Лунные серпы");
                int segments = moon ? 12 : 16;
                for (int i = 0; i < segments; i++) {
                    double a = i / (double) segments, b = (i + 1.0) / segments;
                    double arc = moon ? Math.PI * 1.4 : Math.TAU;
                    Vec3d outerA = at(center, right, up, a * arc - 1, size);
                    Vec3d outerB = at(center, right, up, b * arc - 1, size);
                    Vec3d innerA = at(center, right, up, a * arc - 1, size * (moon ? 1 - .44 * Math.sin(Math.PI * a) : .81));
                    Vec3d innerB = at(center, right, up, b * arc - 1, size * (moon ? 1 - .44 * Math.sin(Math.PI * b) : .81));
                    batch.quad(outerA, outerB, innerB, innerA, i < segments / 3 ? light : color);
                }
                if (!moon) {
                    Vec3d dot = at(center, right, up, 2.4 * spin, size);
                    batch.quad(dot.add(up.multiply(size * .31)), dot.add(right.multiply(size * .25)),
                            dot.subtract(up.multiply(size * .31)), dot.subtract(right.multiply(size * .25)), light);
                }
            }
            case "Шевроны" -> {
                for (int i = 0; i < 2; i++) {
                    Vec3d p = center.add(up.multiply(size * (.64 - i * .88)));
                    Vec3d left = p.add(right.multiply(-size * .72)).subtract(up.multiply(size * .56));
                    Vec3d end = p.add(right.multiply(size * .72)).subtract(up.multiply(size * .56));
                    batch.line(left, p, size * .11, i == 0 ? light : color);
                    batch.line(p, end, size * .11, i == 0 ? light : color);
                }
            }
            case "Импульсные дуги" -> {
                for (int arc = 0; arc < 2; arc++) {
                    double offset = arc * Math.PI, r = size * (arc == 0 ? 1 : .68);
                    for (int i = 0; i < 7; i++) {
                        double a = offset + i * .24, b = a + .24;
                        batch.line(at(center, right, up, a, r), at(center, right, up, b, r), size * .065,
                                Colors.fade(color, .2f + i * .11f), i == 6 ? light : Colors.fade(color, .32f + i * .1f));
                    }
                }
            }
            case "Ионные росчерки" -> {
                Vec3d a = center.subtract(up.multiply(size * 1.15)), b = center.add(right.multiply(size * .32));
                Vec3d c = center.add(up.multiply(size)).subtract(right.multiply(size * .2));
                batch.line(a, b, size * .15, Colors.fade(color, 0), color);
                batch.line(b, c, size * .085, color, light);
                batch.line(a.add(right.multiply(size * .38)), b.add(right.multiply(size * .39)), size * .045,
                        Colors.fade(color, 0), Colors.fade(light, .66f));
            }
            case "Иней" -> {
                for (int i = 0; i < 6; i++) {
                    double a = i * Math.TAU / 6;
                    Vec3d joint = at(center, right, up, a, size * .62);
                    batch.line(center, at(center, right, up, a, size), size * .053, light, color);
                    for (int side = -1; side <= 1; side += 2)
                        batch.line(joint, at(center, right, up, a + side * .32, size * .93), size * .039, color);
                }
            }
            case "Эхо" -> {
                for (int ring = 0; ring < 2; ring++) {
                    double r = size * (ring == 0 ? 1 : .53);
                    int ink = ring == 0 ? color : Colors.fade(light, .62f);
                    for (int i = 0; i < 4; i++) {
                        double a = i * Math.TAU / 4;
                        batch.line(at(center, right, up, a, r), at(center, right, up, a + Math.TAU / 4, r), size * .056, ink);
                    }
                }
            }
            case "Витки" -> {
                Vec3d old = center;
                for (int i = 1; i <= 14; i++) {
                    double t = i / 14.0;
                    Vec3d next = at(center, right, up, t * 9.2, size * t);
                    batch.line(old, next, size * .067, Colors.fade(color, 1f - .69f * (float) t));
                    old = next;
                }
                batch.particle(center, size * .32, "Светлячок", light);
            }
            case "Капли" -> {
                Vec3d tip = center.add(up.multiply(size));
                Vec3d base = center.subtract(up.multiply(size * .25));
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 8, b = (i + 1) * Math.PI / 8;
                    Vec3d l = at(base, right, up.negate(), a, size * .54);
                    Vec3d r = at(base, right, up.negate(), b, size * .54);
                    batch.quad(tip, l, r, tip, i < 3 ? light : color);
                }
            }
            case "Созвездия" -> {
                Vec3d a = at(center, right, up, .5, size), b = at(center, right, up, 2.2, size * .72);
                Vec3d c = at(center, right, up, 4.1, size * .93);
                batch.line(a, b, size * .063, color);
                batch.line(b, c, size * .063, color);
                batch.particle(a, size * .32, "Светлячок", light);
                batch.particle(b, size * .25, "Светлячок", light);
                batch.particle(c, size * .29, "Светлячок", light);
            }
            default -> {
                Vec3d top = center.add(up.multiply(size)), bottom = center.subtract(up.multiply(size * .74));
                Vec3d left = center.subtract(right.multiply(size * .39)), edge = center.add(right.multiply(size * .48));
                Vec3d ridge = center.add(right.multiply(size * .1));
                batch.quad(top, left, bottom, ridge, color);
                batch.quad(top, ridge, bottom, edge, light);
            }
        }
    }

    private static Vec3d at(Vec3d center, Vec3d right, Vec3d up, double angle, double radius) {
        return center.add(right.multiply(Math.cos(angle) * radius)).add(up.multiply(Math.sin(angle) * radius));
    }
}
