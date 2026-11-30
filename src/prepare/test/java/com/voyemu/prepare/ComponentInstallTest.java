package com.voyemu.prepare;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Every declared component of every repository profile must be reached by its install entries. */
public final class ComponentInstallTest {
    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]).toRealPath();
        int profiles = 0, removals = 0;

        try (var entries = Files.list(root.resolve("profiles"))) {
            for (Path recipe : entries.sorted().toList()) {
                Path file = recipe.resolve("profile.json");

                if (!Files.isRegularFile(file)) {
                    continue;
                }

                Map<String, Object> data = Json.object(Json.parse(Files.readString(file)));
                Artifacts.requireComponentsInstalled(data, recipe);
                ++profiles;
                // The view bridge reaches framework.jar only through its own install entry where
                // the profile has one; without it the profile must not prepare.
                List<Object> install = new ArrayList<>();

                for (Object item : Json.list(data.get("install"))) {
                    if (!"component:view-observation".equals(Json.object(item).get("artifact"))) {
                        install.add(item);
                    }
                }

                if (install.size() == Json.list(data.get("install")).size()) {
                    continue;
                }

                Map<String, Object> missing = new LinkedHashMap<>(data);
                missing.put("install", install);

                try {
                    Artifacts.requireComponentsInstalled(missing, recipe);
                    throw new AssertionError("Uninstalled view bridge accepted: " + recipe);
                } catch (Failure expected) {
                    if (!"PREPARATION_COMPONENT_UNUSED".equals(expected.code)) {
                        throw expected;
                    }
                }

                ++removals;
            }
        }

        if (profiles == 0 || removals == 0) {
            throw new AssertionError("No repository profile checked");
        }

        System.out.println(
                "Every declared component of "
                        + profiles
                        + " profiles is installed; "
                        + removals
                        + " profiles without the view bridge install entry rejected");
    }
}
