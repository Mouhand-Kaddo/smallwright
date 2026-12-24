package dev.smallwright.controller;

import android.content.Context;
import android.os.Bundle;
import dev.smallwright.agent.LookStep;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Base64;

final class LookProbe {
    private LookProbe() {}

    static String run(Context context, Bundle arguments) throws Exception {
        String packageName = arguments.getString("lookApp");
        String steps =
                new String(
                        Base64.getDecoder().decode(arguments.getString("lookSteps", "W10=")),
                        StandardCharsets.UTF_8);
        long started = System.nanoTime();
        AppLink.Reply reply =
                LookActivity.look(
                        context,
                        packageName,
                        packageName + arguments.getString("lookActivity", ".MainActivity"),
                        LookStep.fromJson(steps),
                        arguments.getString("lookTheme"),
                        () -> true);
        long millis = (System.nanoTime() - started) / 1_000_000;
        File directory = new File(context.getExternalFilesDir(null), "look");
        directory.mkdirs();
        for (File old : directory.listFiles()) Files.delete(old.toPath());
        for (int i = 0; i < reply.pngs.size(); i++)
            Files.write(new File(directory, i + ".png").toPath(), reply.pngs.get(i));
        return "LOOK done="
                + reply.done
                + " pictures="
                + reply.pngs.size()
                + " failure="
                + reply.failure
                + " problem="
                + reply.problem
                + " crash="
                + (reply.crash == null ? null : new String(reply.crash, StandardCharsets.UTF_8))
                + " millis="
                + millis
                + "\n";
    }
}
