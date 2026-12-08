/*
 * This file is part of ViaProxy - https://github.com/RaphiMC/ViaProxy
 * Copyright (C) 2021-2026 RK_01/RaphiMC and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package net.raphimc.viaproxy.tasks;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.vdurmont.semver4j.Semver;
import net.raphimc.viaproxy.ViaProxy;
import net.raphimc.viaproxy.ui.I18n;
import net.raphimc.viaproxy.ui.ViaProxyWindow;
import net.raphimc.viaproxy.ui.popups.DownloadPopup;
import net.raphimc.viaproxy.util.JarUtil;
import net.raphimc.viaproxy.util.logging.Logger;

import javax.swing.*;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import static net.raphimc.viaproxy.ViaProxy.VERSION;

public class UpdateCheckTask implements Runnable {

    private static final String RELEASE_REPOSITORY = "Peaks2000/ViaProxyPeaks";
    private static final String ARTIFACT_PREFIX = "ViaProxyPeaks-";

    private final boolean hasUI;

    public UpdateCheckTask(final boolean hasUI) {
        this.hasUI = hasUI;
    }

    @Override
    @SuppressWarnings("UnreachableCode")
    public void run() {
        if (VERSION.startsWith("$")) return; // Dev env check
        try {
            final URL url = new URL("https://api.github.com/repos/" + RELEASE_REPOSITORY + "/releases/latest");
            final HttpURLConnection con = (HttpURLConnection) url.openConnection();
            con.setRequestProperty("User-Agent", ViaProxy.DISPLAY_NAME + "/" + VERSION);
            con.setConnectTimeout(5000);
            con.setReadTimeout(5000);

            final JsonObject object;
            try {
                if (con.getResponseCode() != HttpURLConnection.HTTP_OK) return;
                try (InputStream in = con.getInputStream();
                     InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                    object = JsonParser.parseReader(reader).getAsJsonObject();
                }
            } finally {
                con.disconnect();
            }

            final String tag = object.get("tag_name").getAsString();
            final String latestVersion = tag.startsWith("v") ? tag.substring(1) : tag;
            final boolean updateAvailable = new Semver(latestVersion).isGreaterThan(new Semver(VERSION));
            if (updateAvailable) {
                Logger.LOGGER.warn("You are running an outdated version of {}! Latest version: {}", ViaProxy.DISPLAY_NAME, latestVersion);
                if (this.hasUI && JarUtil.getJarFile().isPresent()) {
                    final boolean runsJava8 = System.getProperty("java.version").startsWith("1.8");
                    final String expectedName = ARTIFACT_PREFIX + latestVersion + (runsJava8 ? "+java8.jar" : ".jar");
                    final String expectedUrl = "https://github.com/" + RELEASE_REPOSITORY + "/releases/download/" + tag + "/" + expectedName;
                    JsonArray assets = object.getAsJsonArray("assets");
                    boolean found = false;
                    for (JsonElement asset : assets) {
                        JsonObject assetObject = asset.getAsJsonObject();
                        if (expectedName.equals(assetObject.get("name").getAsString())
                                && expectedUrl.equals(assetObject.get("browser_download_url").getAsString().replace("%2B", "+"))) {
                            found = true;
                            SwingUtilities.invokeLater(() -> this.showUpdateQuestion(expectedName, expectedUrl, latestVersion));
                            break;
                        }
                    }
                    if (!found) SwingUtilities.invokeLater(() -> this.showUpdateWarning(latestVersion));
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void showUpdateWarning(final String latestVersion) {
        JOptionPane.showMessageDialog(ViaProxy.getForegroundWindow(), I18n.get("popup.update.info", VERSION, latestVersion), ViaProxy.DISPLAY_NAME, JOptionPane.WARNING_MESSAGE);
    }

    private void showUpdateQuestion(final String name, final String downloadUrl, final String latestVersion) {
        int chosen = JOptionPane.showConfirmDialog(ViaProxy.getForegroundWindow(), I18n.get("popup.update.info", VERSION, latestVersion) + "\n\n" + I18n.get("popup.update.question"), ViaProxy.DISPLAY_NAME, JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (chosen == JOptionPane.YES_OPTION) {
            final File f = new File(JarUtil.getJarFile().map(File::getParentFile).orElseThrow(), name);
            new DownloadPopup(ViaProxy.getForegroundWindow(), downloadUrl, f, () -> SwingUtilities.invokeLater(() -> {
                JOptionPane.showMessageDialog(ViaProxy.getForegroundWindow(), I18n.get("popup.update.success"), ViaProxy.DISPLAY_NAME, JOptionPane.INFORMATION_MESSAGE);
                try {
                    JarUtil.launch(f);
                    System.exit(0);
                } catch (Throwable e) {
                    Logger.LOGGER.error("Could not start the new {} jar", ViaProxy.DISPLAY_NAME, e);
                    ViaProxyWindow.showException(e);
                }
            }), t -> {
                if (t != null) {
                    Logger.LOGGER.error("Could not download the latest version of {}", ViaProxy.DISPLAY_NAME, t);
                    ViaProxyWindow.showException(t);
                }
            });
        }
    }

}
