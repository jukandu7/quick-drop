// Dashboard files helpers. Loaded before dashboard.js initializes page state.
    function showNotification(
            message = "Download link copied!",
            duration = 2000
    ) {
        clearTimeout(notificationTimer);
        copyNotification.textContent = message;
        copyNotification.classList.add("show");

        notificationTimer = setTimeout(() => {
            copyNotification.classList.remove("show");
        }, duration);
    }

    // Alerts worth seeing even when this tab is in the background.
    let unseenAlerts = 0;
    let baseTitle = null;

    function alertUser(message, duration = 6000) {
        showNotification(message, duration);
        if (!document.hidden) return;
        baseTitle ??= document.title.replace(/^\(\d+\) /, "");
        unseenAlerts++;
        document.title = "(" + unseenAlerts + ") " + baseTitle;
        if ("Notification" in window && Notification.permission === "granted") {
            try {
                new Notification("Quick Drop", {body: message, tag: "quick-drop"});
            } catch (error) {
                // Some browsers only allow notifications from a service worker; the title badge still shows.
            }
        }
    }

    function clearUnseenAlerts() {
        if (document.hidden || unseenAlerts === 0) return;
        unseenAlerts = 0;
        if (baseTitle) document.title = baseTitle;
    }

    function queueReceivedFileNotification(filename) {
        receivedFileNames.push(filename);
        clearTimeout(receivedNotificationTimer);

        receivedNotificationTimer = setTimeout(() => {
            const filenames = receivedFileNames;
            receivedFileNames = [];
            showFileActionNotification("Received", filenames, 6000);
        }, 600);
    }

    function queueUploadedFileNotification(filename) {
        uploadedFileNames.push(filename);
        clearTimeout(uploadedNotificationTimer);

        uploadedNotificationTimer = setTimeout(() => {
            const filenames = uploadedFileNames;
            uploadedFileNames = [];
            showFileActionNotification("Uploaded", filenames, 5000);
        }, 600);
    }

    function showFileActionNotification(action, filenames, duration) {
        const uniqueNames = Array.from(new Set(filenames));

        if (uniqueNames.length === 0) {
            return;
        }

        if (uniqueNames.length === 1) {
            alertUser(
                    action + ' "' + uniqueNames[0] + '".',
                    duration
            );
            return;
        }

        const displayedNames = uniqueNames
                .slice(0, 3)
                .map(name => '"' + name + '"')
                .join(", ");
        const remainingCount = uniqueNames.length - 3;
        const remainingText = remainingCount > 0
                ? ", and " + remainingCount + " more"
                : "";

        alertUser(
                action + " " + uniqueNames.length + " files: "
                + displayedNames + remainingText + ".",
                duration
        );
    }

    function getFileChoices() {
        return Array.from(
                filesList.querySelectorAll(".file-choice")
        );
    }

    function getSelectedFileChoices() {
        return getVisibleFileChoices().filter(choice => choice.checked);
    }

    function getVisibleFileChoices() {
        return getFileChoices().filter(choice => !choice.closest("li").hidden);
    }

    function applyFileFilter() {
        const query = fileSearch.value.trim().toLocaleLowerCase();
        const choices = getFileChoices();
        choices.forEach(choice => {
            const row = choice.closest("li");
            row.hidden = !choice.dataset.filename.toLocaleLowerCase().includes(query);
            if (row.hidden) choice.checked = false;
            row.classList.toggle("is-selected", choice.checked);
        });
        const originalOrder = [...choices];
        const focused = document.activeElement;
        choices.sort((a, b) => {
            if (fileSort.value === "expiration") {
                const expiry = choice => Date.parse(choice.closest("li").dataset.expiresAt) || Infinity;
                const difference = expiry(a) - expiry(b);
                if (difference && !Number.isNaN(difference)) return difference;
            }
            if (fileSort.value === "uploaded" || fileSort.value === "uploaded-desc") {
                // Files without a known date sort as the oldest.
                const uploaded = choice => Date.parse(choice.closest("li").dataset.uploadedAt) || 0;
                const difference = uploaded(a) - uploaded(b);
                if (difference) return fileSort.value === "uploaded-desc" ? -difference : difference;
            }
            const order = a.dataset.filename.localeCompare(b.dataset.filename, undefined, {numeric: true, sensitivity: "base"});
            return fileSort.value === "name-desc" ? -order : order;
        });
        if (choices.some((choice, index) => choice !== originalOrder[index])) {
            choices.forEach(choice => filesList.appendChild(choice.closest("li")));
            if (focused && filesList.contains(focused) && !focused.closest("li").hidden) {
                focused.focus({preventScroll: true});
            }
        }
        const visible = getVisibleFileChoices().length;
        const resultMessage = visible + " of " + choices.length + " files";
        if (fileResults.textContent !== resultMessage) fileResults.textContent = resultMessage;
        noMatches.hidden = choices.length === 0 || visible !== 0;
    }

    function relativeExpiration(expiresAt, now = Date.now()) {
        if (!expiresAt) return "";
        const remaining = Date.parse(expiresAt) - now;
        if (!Number.isFinite(remaining)) return "";
        if (remaining <= 0) return "Expired — awaiting removal";
        if (remaining < 60000) return "Expires in less than a minute";
        const unit = remaining < 3600000 ? "minute" : remaining < 86400000 ? "hour" : "day";
        const duration = unit === "minute" ? 60000 : unit === "hour" ? 3600000 : 86400000;
        const count = Math.ceil(remaining / duration);
        return "Expires in about " + count + " " + unit + (count === 1 ? "" : "s");
    }

    function updateFileExpirationLabels() {
        getFileChoices().forEach(choice => {
            const row = choice.closest("li");
            const label = row.querySelector(".expiration-relative");
            if (!label) return;
            const message = relativeExpiration(row.dataset.expiresAt);
            if (label.textContent !== message) label.textContent = message;
            label.hidden = !message;
        });
    }

    function clearFileSelection() {
        if (fileActionInProgress) return;
        getFileChoices().forEach(choice => choice.checked = false);
        updateFileControls();
        selectAllButton.focus();
    }

    function showStorage(label, percent) {
        storageStatus.textContent = label;
        const bar = document.getElementById("storage-bar");
        if (bar && Number.isFinite(percent)) {
            bar.value = percent;
            bar.dataset.level = percent >= 90 ? "full" : percent >= 75 ? "high" : "ok";
        }
    }

    function updateFileControls() {
        updateFileExpirationLabels();
        applyFileFilter();
        const choices = getVisibleFileChoices();
        const selectedCount = choices
                .filter(choice => choice.checked).length;

        fileActions.hidden = getFileChoices().length === 0;
        selectAllButton.hidden = fileActions.hidden;
        document.getElementById("file-management").hidden = fileActions.hidden;
        document.getElementById("file-tools").hidden = fileActions.hidden;
        emptyMessage.hidden = getFileChoices().length !== 0;
        const managementSelection = document.getElementById("management-selection");
        const managementMessage = selectedCount === 0
                ? "Select files above to manage them."
                : selectedCount + (selectedCount === 1 ? " file selected." : " files selected.");
        if (managementSelection.textContent !== managementMessage) managementSelection.textContent = managementMessage;
        const selectionMessage = selectedCount === 0
                ? "No files selected"
                : selectedCount + " of " + choices.length + " shown selected";
        clearSelectionButton.disabled = fileActionInProgress || selectedCount === 0;
        downloadSelectedButton.textContent = selectedCount === 0 ? "Download selected"
                : selectedCount === 1 ? "Download 1 file" : "Download " + selectedCount + " files";
        shareSelectedButton.textContent = selectedCount === 0 ? "Share selected files"
                : selectedCount === 1 ? "Share 1 file" : "Share " + selectedCount + " files";
        selectionHelp.textContent = selectedCount === 0 ? "Use the checkboxes below to select files."
                : selectedCount === 1 ? "Download here, or share a download link."
                : "Downloads as one ZIP. Share creates a link.";
        if (selectionStatus.textContent !== selectionMessage) selectionStatus.textContent = selectionMessage;
        shareSelectedButton.disabled = fileActionInProgress
                || selectedCount === 0 || connectionState !== "connected" || !shareBaseUrl;
        downloadSelectedButton.disabled = fileActionInProgress
                || selectedCount === 0;
        deleteSelectedButton.disabled = fileActionInProgress
                || selectedCount === 0;
        revokeSelectedButton.disabled = fileActionInProgress || selectedCount === 0;
        selectAllButton.disabled = fileActionInProgress || choices.length === 0
                || choices.every(choice => choice.checked);
        fileSearch.disabled = fileActionInProgress;
        fileSort.disabled = fileActionInProgress;
        choices.forEach(choice => choice.disabled = fileActionInProgress);
        selectAllButton.textContent = "Select all shown";
    }

    function downloadSelectedFiles(choices) {
        if (fileActionInProgress || choices.length === 0) {
            return;
        }

        // A native download streams to disk instead of buffering a large Blob.
        // Each request has its own target so another click won't interrupt it.
        const target = document.createElement("iframe");
        target.name = "download-" + (++downloadRequestCount);
        target.title = "Selected file download";
        target.hidden = true;
        target.addEventListener("load", () => {
            const page = target.contentDocument;
            if (!page || page.URL === "about:blank") {
                return;
            }

            // Attachments go to the browser; only an error page loads here.
            let message = "Download could not start. Check your connection and try again.";
            if (page.contentType === "text/plain") {
                message = page.body.textContent.trim() || message;
            } else if (page.contentType === "application/json") {
                try {
                    message = JSON.parse(page.body.textContent).message || message;
                } catch (error) {
                    // Keep the friendly fallback if the response is not valid JSON.
                }
            }
            fileActionStatus.textContent = message;
            showNotification(message, 6000);
            syncAvailableFiles();
            target.remove();
        });
        document.body.appendChild(target);

        const form = document.createElement("form");
        form.method = "post";
        form.action = "/download/selected";
        form.target = target.name;
        const csrfInput = document.createElement("input");
        csrfInput.type = "hidden";
        csrfInput.name = "_csrf";
        csrfInput.value = document.getElementById("csrf-token").content;
        form.appendChild(csrfInput);
        form.hidden = true;
        choices.forEach(choice => {
            const input = document.createElement("input");
            input.type = "hidden";
            input.name = "tokens";
            input.value = choice.value;
            form.appendChild(input);
        });
        document.body.appendChild(form);
        form.submit();
        form.remove();

        const message = choices.length === 1
                ? "Download requested. Check your browser's downloads."
                : "ZIP download requested for " + choices.length
                        + " files. Check your browser's downloads.";
        fileActionStatus.textContent = message;
        showNotification(message, 4000);
    }

    async function createShareLink(choices) {
        if (fileActionInProgress || choices.length === 0
                || connectionState !== "connected" || !shareBaseUrl) {
            return;
        }

        const tokens = choices.map(choice => choice.value);
        const filenames = choices.map(choice => choice.dataset.filename);
        let sharePath = choices[0].dataset.sharePath;
        let sharedFileCount = 1;
        fileActionInProgress = true;
        updateFileControls();
        shareResult.hidden = true;
        shareFeedback.textContent = "";
        fileActionStatus.textContent = "Creating download link...";

        try {
            if (choices.length > 1) {
                const response = await fetch("/share/bundles", {
                    method: "POST",
                    headers: {"Content-Type": "application/json", "X-CSRF-Token": document.getElementById("csrf-token").content},
                    body: JSON.stringify({tokens})
                });
                const result = await response.json();

                if (!response.ok) {
                    fileActionStatus.textContent = result.message;
                    scheduleAvailableFilesSync();
                    return;
                }

                sharePath = result.sharePath;
                sharedFileCount = result.fileCount;
            }

            if (!shareBaseUrl || connectionState !== "connected") {
                fileActionStatus.textContent = "Reconnect to Quick Drop, then create the download link again.";
                return;
            }
            const shareLink = new URL(sharePath, shareBaseUrl + "/").href;
            const availableTokens = new Set(
                    getFileChoices().map(choice => choice.value)
            );
            if (tokens.some(token => !availableTokens.has(token))) {
                fileActionStatus.textContent =
                        "The selected files changed. Check your selection "
                        + "and create a new link.";
                scheduleAvailableFilesSync();
                return;
            }
            showShareResult(shareLink, sharedFileCount);
            lastShareTokens = new Set(tokens);
            shareFilesLabel.textContent = filenames.length === 1
                    ? "Recipient downloads: " + filenames[0]
                    : "Recipient downloads one ZIP containing " + sharedFileCount + " files:\n" + filenames.join("\n");
            try {
                await copyText(shareLink);
            } catch (error) {
                fileActionStatus.textContent = "Download link created. Copying was blocked; scan the QR code or copy the displayed link.";
                shareFeedback.textContent = fileActionStatus.textContent;
                showNotification("Download link created. Scan the QR code to use it.", 5000);
                return;
            }
            showNotification(
                    sharedFileCount === 1
                            ? "Download link created and copied!"
                            : "Download link for " + sharedFileCount
                                    + " files created and copied!",
                    4000
            );

            shareFeedback.textContent = "Download link copied. Send it to your recipient.";
            fileActionStatus.textContent = sharedFileCount === 1
                    ? "File link copied."
                    : "One link for " + sharedFileCount + " files copied.";
        } catch (error) {
            fileActionStatus.textContent =
                    "The download link could not be created. Please try again.";
        } finally {
            fileActionInProgress = false;
            updateFileControls();
        }
    }

    function showShareResult(url, fileCount) {
        lastSharePath = new URL(url).pathname;
        lastShareUrl = url;
        shareUrl.href = url;
        shareUrl.textContent = url;
        shareQr.src = "/qr?text=" + encodeURIComponent(url);
        shareQr.alt = fileCount === 1
                ? "QR code for one shared file"
                : "QR code for " + fileCount + " shared files";
        shareResult.hidden = false;
        updateConnectionTools();
        shareResult.focus({preventScroll: true});
        shareResult.scrollIntoView({block: "nearest"});
    }

    function scheduleAvailableFilesSync() {
        clearTimeout(fileSyncTimer);
        fileSyncTimer = setTimeout(syncAvailableFiles, 100);
    }

    async function syncAvailableFiles() {
        if (fileSyncInProgress) {
            return;
        }

        fileSyncInProgress = true;

        try {
            const response = await fetch("/api/files", {cache: "no-store"});

            if (!response.ok) {
                return;
            }

            const snapshot = await response.json();
            const activeTokens = new Set();

            snapshot.files.forEach(file => {
                activeTokens.add(file.shareToken);
                addFileToList(
                        file.filename,
                        "/share/" + file.shareToken,
                        file.shareToken,
                        file.expirationLabel, file.sizeLabel, file.expiresAt,
                        file.uploadedAt, file.uploadedLabel,
                        file.thumbnailUrl, file.typeLabel
                );
            });

            Array.from(
                    filesList.querySelectorAll("li[data-share-token]")
            ).forEach(item => {
                if (!activeTokens.has(item.dataset.shareToken)) {
                    removeFileFromPage(item.dataset.shareToken);
                }
            });

            showStorage(snapshot.storageLabel, snapshot.storagePercent);
            updateFileControls();
        } catch (error) {
            // EventSource reconnects automatically if the server restarts.
        } finally {
            fileSyncInProgress = false;
        }
    }

    function findFileLink(filename) {
        return Array.from(filesList.querySelectorAll("a[data-filename]"))
                .find(link => link.dataset.filename === filename);
    }

    function addFileToList(
            filename,
            sharePath,
            shareToken,
            expirationLabel,
            sizeLabel,
            expiresAt,
            uploadedAt,
            uploadedLabel,
            thumbnailUrl,
            typeLabel
    ) {
        const existingLink = findFileLink(filename);

        if (existingLink) {
            const existingItem = existingLink.closest("li");
            const existingChoice = existingItem.querySelector(".file-choice");

            if (existingChoice.value !== shareToken) {
                existingChoice.checked = false;
                invalidateShareResult(existingChoice.value);
            }

            existingItem.dataset.shareToken = shareToken;
            if (expiresAt !== undefined) existingItem.dataset.expiresAt = expiresAt || "";
            if (sizeLabel !== undefined) existingItem.querySelector(".file-size").textContent = sizeLabel;
            if (uploadedAt !== undefined) existingItem.dataset.uploadedAt = uploadedAt || "";
            if (uploadedLabel !== undefined) existingItem.querySelector(".uploaded").textContent = uploadedLabel;
            const existingThumb = existingItem.querySelector(".file-thumb");
            if (existingThumb && (thumbnailUrl !== undefined || typeLabel !== undefined)) {
                renderFileThumb(existingThumb, thumbnailUrl, typeLabel ?? typeLabelFor(filename));
            }
            existingLink.href = "/download?filename="
                    + encodeURIComponent(filename);

            existingChoice.value = shareToken;
            existingChoice.dataset.sharePath = sharePath;

            existingItem.querySelector(".expiration")
                    .textContent = expirationLabel;
            updateFileControls();
            return;
        }

        const listItem = document.createElement("li");
        const checkbox = document.createElement("input");
        const details = document.createElement("span");
        const link = document.createElement("a");
        const expirationText = document.createElement("small");
        const relativeText = document.createElement("small");
        relativeText.className = "expiration-relative";
        const sizeText = document.createElement("small");
        sizeText.className = "file-size";
        sizeText.textContent = sizeLabel || "Checking size…";
        listItem.dataset.expiresAt = expiresAt || "";
        // A fresh upload has no server timestamp yet; the next sync fills it in.
        listItem.dataset.uploadedAt = uploadedAt || new Date().toISOString();
        const uploadedText = document.createElement("small");
        uploadedText.className = "uploaded";
        uploadedText.textContent = uploadedLabel || "Uploaded just now";

        listItem.dataset.shareToken = shareToken;
        checkbox.type = "checkbox";
        checkbox.className = "file-choice";
        checkbox.value = shareToken;
        checkbox.dataset.filename = filename;
        checkbox.dataset.sharePath = sharePath;
        checkbox.setAttribute("aria-label", "Select " + filename);
        details.className = "file-details";
        link.href = "/download?filename=" + encodeURIComponent(filename);
        link.dataset.filename = filename;
        link.textContent = filename;
        expirationText.className = "expiration";
        expirationText.textContent = expirationLabel;

        details.appendChild(link);
        details.appendChild(sizeText);
        details.appendChild(uploadedText);
        details.appendChild(relativeText);
        details.appendChild(expirationText);
        const thumb = document.createElement("span");
        thumb.className = "file-thumb";
        thumb.setAttribute("aria-hidden", "true");
        renderFileThumb(thumb, thumbnailUrl, typeLabel ?? typeLabelFor(filename));
        listItem.appendChild(checkbox);
        listItem.appendChild(thumb);
        listItem.appendChild(details);
        filesList.appendChild(listItem);

        updateFileControls();
    }

    // Matches ThumbnailService.typeLabel for rows added before the server's next list arrives.
    function typeLabelFor(filename) {
        const match = /\.([^.]+)$/.exec(filename || "");
        const extension = match ? match[1].toUpperCase() : "";
        return extension && extension.length <= 4 ? extension : "FILE";
    }

    function renderFileThumb(thumb, thumbnailUrl, typeLabel) {
        const source = thumbnailUrl || "";
        const label = typeLabel || "FILE";
        if (thumb.dataset.src === source && thumb.dataset.label === label) return;
        thumb.dataset.src = source;
        thumb.dataset.label = label;
        if (source) {
            const image = document.createElement("img");
            image.className = "file-thumb-img";
            image.loading = "lazy";
            image.alt = "";
            image.src = source;
            thumb.replaceChildren(image);
            thumb.classList.add("has-image");
        } else {
            thumb.classList.remove("has-image");
            thumb.textContent = label;
        }
    }

    // A preview that fails to load (unsupported or damaged image) falls back to its type label.
    function showThumbLabel(image) {
        const thumb = image.closest(".file-thumb");
        if (!thumb) return;
        thumb.classList.remove("has-image");
        thumb.textContent = thumb.dataset.label || "FILE";
    }

    function describeFileSelection(choices) {
        const names = choices.slice(0, 5).map(choice => '• ' + (choice.dataset?.filename || "Selected file"));
        if (choices.length > 5) names.push("…and " + (choices.length - 5) + " more.");
        return choices.length + (choices.length === 1 ? " selected file:\n" : " selected files:\n") + names.join("\n");
    }

    async function revokeDownloadLinks(choices) {
        if (fileActionInProgress || choices.length === 0) return;
        if (!window.confirm("Disable existing links for " + describeFileSelection(choices)
                + "\n\nExisting links, including combined links containing these files, will stop working."
                + " The files will be kept. You can create new links afterward.")) return;
        const tokens = choices.map(choice => choice.value);
        fileActionInProgress = true;
        updateFileControls();
        fileActionStatus.textContent = "Disabling existing links...";
        try {
            const response = await fetch("/share-links", {
                method: "DELETE",
                headers: {"Content-Type": "application/json", "X-CSRF-Token": document.getElementById("csrf-token").content},
                body: JSON.stringify({tokens})
            });
            const result = await response.json();
            fileActionStatus.textContent = result.message;
            if (response.ok) {
                result.revokedTokens.forEach(invalidateShareResult);
                scheduleAvailableFilesSync();
            }
        } catch (error) {
            fileActionStatus.textContent = "Could not confirm whether the links were disabled. Reconnect and refresh the file list before trying again.";
        } finally {
            fileActionInProgress = false;
            updateFileControls();
        }
    }

    async function deleteFiles(choices) {
        if (fileActionInProgress || choices.length === 0) {
            return;
        }

        const tokens = choices.map(choice => choice.value);
        const filenamesByToken = new Map(
                choices.map(choice => [choice.value, choice.dataset.filename])
        );
        if (!window.confirm(
                "Permanently delete " + describeFileSelection(choices)
                + "\n\nThis cannot be undone. These files and their download links will be removed from Quick Drop."
                + " Copies already downloaded to other devices will not be deleted."
        )) {
            return;
        }

        fileActionInProgress = true;
        updateFileControls();
        fileActionStatus.textContent = "Deleting selected files...";

        try {
            const response = await fetch("/files", {
                method: "DELETE",
                headers: {"Content-Type": "application/json", "X-CSRF-Token": document.getElementById("csrf-token").content},
                body: JSON.stringify({tokens})
            });
            const result = await response.json();

            if (!response.ok) {
                fileActionStatus.textContent = result.message;
                return;
            }

            const deletedFilenames = result.deletedTokens
                    .map(token => filenamesByToken.get(token))
                    .filter(Boolean);

            result.deletedTokens.forEach(removeFileFromPage);

            showStorage(result.storageLabel, result.storagePercent);
            fileActionStatus.textContent = result.message;
            updateFileControls();
            showFileActionNotification(
                    "Deleted",
                    deletedFilenames,
                    5000
            );
        } catch (error) {
            fileActionStatus.textContent =
                    "The files could not be deleted because the server "
                    + "could not be reached.";
        } finally {
            fileActionInProgress = false;
            updateFileControls();
            scheduleAvailableFilesSync();
        }
    }

    function removeFileFromPage(token) {
        getFileChoices()
                .find(choice => choice.value === token)
                ?.closest("li")
                .remove();
        invalidateShareResult(token);
    }

    function invalidateShareResult(token) {
        if (lastShareTokens.has(token)) {
            shareResult.hidden = true;
            lastShareUrl = "";
            lastSharePath = "";
            lastShareTokens.clear();
        }
    }
