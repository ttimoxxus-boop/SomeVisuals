package com.somevisuals.client.render;

import com.somevisuals.client.util.Colors;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

final class LightningEffect extends KillEffectInstance {
    static final double IMPACT = .11;
    private static final int MAIN_DEPTH = 5;
    private static final int BRANCH_COUNT = 7;
    private final List<Stroke> strokes = new ArrayList<>();
    private final List<GroundArc> groundArcs = new ArrayList<>();
    private final Vec3d[] sparks = new Vec3d[30];
    private final int[] sparkSeeds = new int[30];

    LightningEffect(FrozenLivingSnapshot player, int tint, double size, long seed, double lifetime) {
        super(player, tint, size, seed, lifetime);
        var random = new Random(seed);
        buildMainBolt(random);
        buildBranches(random);
        buildGroundArcs(random);
        for (int i = 0; i < sparks.length; i++) {
            double angle = random.nextDouble(Math.TAU);
            double speed = random.nextDouble(1.4, 5.2) * size;
            sparks[i] = new Vec3d(Math.cos(angle) * speed, random.nextDouble(1.6, 5.6) * size,
                    Math.sin(angle) * speed);
            sparkSeeds[i] = random.nextInt();
        }
    }

    private void buildMainBolt(Random random) {
        Vec3d top = new Vec3d(random.nextDouble(-2.2, 2.2) * size, 17.0,
                random.nextDouble(-2.2, 2.2) * size);
        Vec3d bottom = new Vec3d(0, 0, 0);
        List<Vec3d> points = new ArrayList<>();
        jag(points, top, bottom, MAIN_DEPTH, .095 * Math.max(.7, size), random, true);
        addPath(points, 0f, 1f, 1f, 1f, random, true);
    }

    private void buildBranches(Random random) {
        // Branches attached to the main bolt grow from the same sky-to-ground path.
        List<Vec3d> mainPoints = new ArrayList<>();
        mainPoints.addAll(mainPath);
        if (mainPoints.size() < 4) return;
        for (int b = 0; b < BRANCH_COUNT; b++) {
            float attachT = .24f + (b + random.nextFloat() * .7f) / BRANCH_COUNT * .58f;
            attachT = Math.clamp(attachT, .2f, .86f);
            int index = Math.clamp((int) (attachT * (mainPoints.size() - 1)), 1, mainPoints.size() - 2);
            Vec3d attach = mainPoints.get(index);
            double angle = random.nextDouble(Math.TAU);
            double length = random.nextDouble(2.2, 5.0) * size;
            Vec3d end = attach.add(Math.cos(angle) * length, -random.nextDouble(1.2, 3.4), Math.sin(angle) * length);
            end = new Vec3d(end.x, Math.max(.12, end.y), end.z);
            List<Vec3d> branch = new ArrayList<>();
            jag(branch, attach, end, 4, .12 * Math.max(.7, size), random, true);
            float endProgress = Math.min(1f, attachT + .10f);
            addPath(branch, attachT, endProgress, .58f, .30f, random, false);

            // One small sub-branch off each of the longer forks.
            if (b % 2 == 0 && branch.size() > 5) {
                int subIndex = Math.clamp(3 + random.nextInt(Math.max(1, branch.size() - 5)), 2, branch.size() - 2);
                Vec3d subStart = branch.get(subIndex);
                double subAngle = angle + random.nextDouble(-1.1, 1.1);
                double subLen = random.nextDouble(1.0, 2.2) * size;
                Vec3d subEnd = subStart.add(Math.cos(subAngle) * subLen, -random.nextDouble(.6, 1.8),
                        Math.sin(subAngle) * subLen);
                subEnd = new Vec3d(subEnd.x, Math.max(.08, subEnd.y), subEnd.z);
                List<Vec3d> sub = new ArrayList<>();
                jag(sub, subStart, subEnd, 3, .15 * Math.max(.7, size), random, true);
                float subStartT = attachT + (endProgress - attachT) * (subIndex / (float) (branch.size() - 1));
                addPath(sub, subStartT, Math.min(1f, subStartT + .06f), .32f, .14f, random, false);
            }
        }
    }

    private final List<Vec3d> mainPath = new ArrayList<>();

    private void addPath(List<Vec3d> points, float startProgress, float endProgress,
                         float width, float taper, Random random, boolean main) {
        if (main) mainPath.addAll(points);
        int n = points.size();
        for (int i = 1; i < n; i++) {
            Vec3d a = points.get(i - 1), b = points.get(i);
            if (a.squaredDistanceTo(b) < 1e-8) continue;
            float t0 = (i - 1) / (float) (n - 1), t1 = i / (float) (n - 1);
            float widthT = width * (1f - (1f - taper) * (t0 + t1) * .5f);
            strokes.add(new Stroke(a, b,
                    startProgress + (endProgress - startProgress) * t0,
                    startProgress + (endProgress - startProgress) * t1,
                    widthT, random.nextFloat()));
        }
    }

    private void buildGroundArcs(Random random) {
        int count = 6;
        for (int i = 0; i < count; i++) {
            double angle = i * Math.TAU / count + random.nextDouble(-.35, .35);
            double reach = random.nextDouble(1.4, 3.6) * size;
            Vec3d start = new Vec3d(Math.cos(angle) * .15 * size, .03, Math.sin(angle) * .15 * size);
            Vec3d end = new Vec3d(Math.cos(angle) * reach, .03, Math.sin(angle) * reach);
            List<Vec3d> pts = new ArrayList<>();
            jag(pts, start, end, 3, .20 * Math.max(.7, size), random, true);
            for (int j = 1; j < pts.size(); j++) {
                Vec3d a = pts.get(j - 1), b = pts.get(j);
                if (a.squaredDistanceTo(b) < 1e-8) continue;
                groundArcs.add(new GroundArc(a, b, .34f * (1f - .5f * j / pts.size()), random.nextFloat()));
            }
        }
    }

    private static void jag(List<Vec3d> out, Vec3d a, Vec3d b, int depth, double jitter,
                            Random random, boolean first) {
        if (first) out.add(a);
        if (depth <= 0) {
            out.add(b);
            return;
        }
        Vec3d mid = a.lerp(b, .5);
        double len = a.distanceTo(b);
        Vec3d offset = new Vec3d(random.nextDouble(-1, 1), random.nextDouble(-.35, .35),
                random.nextDouble(-1, 1)).multiply(len * jitter);
        mid = mid.add(offset);
        jag(out, a, mid, depth - 1, jitter * .56, random, false);
        jag(out, mid, b, depth - 1, jitter * .56, random, false);
    }

    @Override void render(MatrixStack matrices, VertexConsumerProvider.Immediate consumers, Vec3d camPos) {
        Vec3d origin = player.position.subtract(camPos).add(0, .025, 0);
        var mesh = new KillEffectMesh(matrices, consumers, KillEffectMesh.GLOW);
        double sinceImpact = age - IMPACT;
        float descent = sinceImpact < 0 ? (float) Math.clamp(age / IMPACT, 0, 1) : 1f;
        float strike = strikeIntensity(sinceImpact);
        if (strike > .01f) {
            for (Stroke s : strokes) {
                float growth = Math.clamp((descent - s.fromProgress) / Math.max(1e-4f, s.toProgress - s.fromProgress), 0f, 1f);
                if (growth <= 0f) continue;
                Vec3d from = origin.add(waver(s.a));
                Vec3d to = origin.add(waver(s.a.lerp(s.b, growth)));
                float flicker = .80f + .20f * (float) Math.sin(age * 82 + s.seedPhase * 23 + s.toProgress * 17);
                float power = Math.clamp(strike * flicker, 0f, 1.35f);
                drawBolt(mesh, from, to, s.width, power);
            }
        }

        if (sinceImpact < 0) {
            consumers.draw(KillEffectMesh.GLOW);
            return;
        }

        double p = Math.clamp(sinceImpact / Math.max(.01, lifetime - IMPACT), 0, 1);
        float arcFade = (float) Math.exp(-sinceImpact * 11.5) * .95f;
        if (arcFade > .02f) {
            for (GroundArc arc : groundArcs) {
                float flicker = .75f + .25f * (float) Math.sin(age * 90 + arc.seedPhase * 19);
                float power = Math.clamp(arcFade * flicker, 0f, 1f);
                Vec3d from = origin.add(arc.a);
                Vec3d to = origin.add(arc.b);
                int outer = Colors.fade(tint, .35f * power);
                int core = Colors.fade(0xFFFFF4D8, .92f * power);
                mesh.tube(from, to, .050 * arc.width * size, outer, outer);
                mesh.tube(from, to, .017 * arc.width * size, core, core);
            }
        }

        // Bright impact flash + expanding shockwaves.
        float flash = (float) Math.exp(-sinceImpact * 9.5);
        if (flash > .015f) {
            mesh.sphere(origin.add(0, .34 * size, 0), (.48 + .95 * (1 - Math.exp(-sinceImpact * 7))) * size,
                    Colors.fade(Colors.lerp(0xFFFFF2D8, tint, .35f), Math.min(1f, flash * .62f)), true, age * 4);
        }
        mesh.ring(origin, (.08 + 3.1 * (1 - Math.pow(1 - p, 3))) * size, .19 * size, 0,
                Colors.fade(tint, (float) (1 - p)));
        float afterglow = (float) Math.exp(-sinceImpact * 14);
        mesh.ring(origin.add(0, .012, 0), (.06 + p * 1.15) * size, .40 * size, 0,
                Colors.fade(0xFFD8EFFF, afterglow * .78f));
        double echo = KillEffectMesh.unit((sinceImpact - .10) / Math.max(.05, lifetime - IMPACT - .10));
        if (echo > 0) mesh.ring(origin.add(0, .027, 0), (.12 + 2.45 * (1 - Math.pow(1 - echo, 3))) * size,
                .06 * size, 0, Colors.fade(tint, (float) (.44 * Math.sin(echo * Math.PI) * (1 - echo))));
        double echo2 = KillEffectMesh.unit((sinceImpact - .20) / Math.max(.05, lifetime - IMPACT - .20));
        if (echo2 > 0) mesh.ring(origin.add(0, .035, 0), (.10 + 2.0 * (1 - Math.pow(1 - echo2, 3))) * size,
                .045 * size, 0, Colors.fade(0xFFFFD9A0, (float) (.30 * Math.sin(echo2 * Math.PI) * (1 - echo2))));

        float sparkFade = (float) Math.clamp(1 - sinceImpact / Math.max(.15, lifetime - IMPACT), 0, 1);
        if (sparkFade > .01f) {
            for (int i = 0; i < sparks.length; i++) {
                Vec3d velocity = sparks[i];
                Vec3d point = origin.add(velocity.multiply(sinceImpact)).add(0, -3.9 * sinceImpact * sinceImpact, 0);
                if (point.y < origin.y) continue;
                float alpha = sparkFade * (.72f + .28f * (float) Math.sin(age * 40 + sparkSeeds[i] * .0001));
                int base = Colors.fade((sparkSeeds[i] & 3) == 0 ? tint : 0xFFFFF6DC, alpha);
                mesh.shard(point, velocity.normalize().multiply(.17 * size * (1 - p)), .031 * size, base);
                Vec3d tail = point.subtract(velocity.add(0, -7.8 * sinceImpact, 0).normalize()
                        .multiply(.20 * size * (1 - p)));
                mesh.tube(tail, point, .012 * size, Colors.fade(base, 0), Colors.fade(base, .68f));
            }
        }
        consumers.draw(KillEffectMesh.GLOW);
    }

    /** Main strike during descent, then decaying afterglow with heavy restrikes. */
    private float strikeIntensity(double sinceImpact) {
        if (sinceImpact < 0) return .86f + .14f * (float) Math.sin(age * 115);
        if (sinceImpact > .62) return 0f;
        float base = (float) Math.exp(-sinceImpact * 8.5) * (.74f + .26f * (float) Math.sin(sinceImpact * 92 + 1.1));
        float restrike = pulse(sinceImpact, .10, .045) * .95f
                + pulse(sinceImpact, .22, .040) * .70f
                + pulse(sinceImpact, .36, .035) * .42f;
        return Math.clamp(base + restrike, 0f, 1.25f);
    }

    private static float pulse(double t, double at, double width) {
        double x = (t - at) / width;
        if (x < -2.2 || x > 3.2) return 0f;
        return (float) (Math.exp(-x * x) * (x < 0 ? Math.clamp((x + 2.2) / 1.2, 0, 1) : 1.0));
    }

    private void drawBolt(KillEffectMesh mesh, Vec3d from, Vec3d to, float width, float power) {
        float f = Math.clamp(power, 0f, 1.25f);
        double w = width * size;
        int outer = Colors.fade(tint, Math.min(1f, .26f * f));
        int mid = Colors.fade(Colors.lerp(tint, 0xFFFFFFFF, .28f), Math.min(1f, .58f * f));
        int core = Colors.fade(0xFFFFFFFF, Math.min(1f, .96f * f));
        mesh.tube(from, to, .115 * w, outer, outer);
        mesh.tube(from, to, .048 * w, mid, mid);
        mesh.tube(from, to, .017 * w, core, core);
    }

    private Vec3d waver(Vec3d point) {
        double drift = size * .08 * Math.min(1, Math.max(0, point.y));
        return point.add(Math.sin(age * 74 + point.y * 1.9) * drift, 0,
                Math.cos(age * 81 + point.y * 1.3) * drift);
    }

    private record Stroke(Vec3d a, Vec3d b, float fromProgress, float toProgress, float width, float seedPhase) {}
    private record GroundArc(Vec3d a, Vec3d b, float width, float seedPhase) {}
}
