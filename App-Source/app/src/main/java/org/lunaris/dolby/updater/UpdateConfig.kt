/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.dolby.updater

/**
 * Single source of truth for the new repository update layout.
 *
 * The app reads a small HTTPS-hosted JSON manifest from the repository.
 * GitHub Releases only host the files; they are not used as the update index.
 */
object UpdateConfig {
    const val REPO_OWNER = "PandeyJI-9"
    const val REPO_NAME = "Dolby-Atmos-Port-F4"
    const val REPO_BRANCH = "main"

    const val APP_MANIFEST_PATH = "updates/app-update.json"
    const val MODULE_MANIFEST_PATH = "updates/dax-module.json"

    const val REPO_URL = "https://github.com/" + REPO_OWNER + "/" + REPO_NAME
    const val RELEASES_URL = REPO_URL + "/releases"

    const val APP_MANIFEST_URL = "https://raw.githubusercontent.com/" +
        REPO_OWNER + "/" + REPO_NAME + "/" + REPO_BRANCH + "/" + APP_MANIFEST_PATH
    const val MODULE_MANIFEST_URL = "https://raw.githubusercontent.com/" +
        REPO_OWNER + "/" + REPO_NAME + "/" + REPO_BRANCH + "/" + MODULE_MANIFEST_PATH
}
