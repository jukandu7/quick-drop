// Page state, event bindings, and startup. Helpers are loaded first.
    const uploadForm = document.getElementById("upload-form");
    const fileInput = document.getElementById("file");
    const browseFilesButton = document.getElementById("browse-files");
    const dropZone = document.getElementById("drop-zone");
    const uploadQueue = document.getElementById("upload-queue");
    const uploadStatus = document.getElementById("upload-status");
    const retryFailedButton = document.getElementById("retry-failed");
    const retryNote = document.getElementById("retry-note");
    const expirationSelect = document.getElementById("expiration");
    const filesList = document.getElementById("files-list");
    const fileSearch = document.getElementById("file-search");
    const fileSort = document.getElementById("file-sort");
    const fileResults = document.getElementById("file-results");
    const noMatches = document.getElementById("no-matches");
    const emptyMessage = document.getElementById("empty-message");
    const storageStatus = document.getElementById("storage-status");
    let shareBaseUrl = null;
    const connectionStatus = document.getElementById("connection-status");
    const connectionHelp = document.getElementById("connection-help");
    const ownerUnlock = document.getElementById("owner-unlock");
    const ownerAddress = document.getElementById("owner-address");
    const ownerQr = document.getElementById("owner-qr");
    const copyOwnerButton = document.getElementById("copy-owner-link");
    const networkStatus = document.getElementById("network-status");
    const shareNetworkStatus = document.getElementById("share-network-status");
    const shareResult = document.getElementById("share-result");
    const shareQr = document.getElementById("share-qr");
    const shareUrl = document.getElementById("share-url");
    const shareFeedback = document.getElementById("share-feedback");
    const shareFilesLabel = document.getElementById("share-files-label");
    const copyAgainButton = document.getElementById("copy-again");
    const receiveTools = document.getElementById("receive-tools");
    const receiveStartControls =
            document.getElementById("receive-start-controls");
    const receiveExpiration =
            document.getElementById("receive-expiration");
    const startReceivingButton =
            document.getElementById("start-receiving");
    const receiveStatus = document.getElementById("receive-status");
    const receiveResult = document.getElementById("receive-result");
    const receiveQr = document.getElementById("receive-qr");
    const receiveUrl = document.getElementById("receive-url");
    const receiveExpirationLabel =
            document.getElementById("receive-expiration-label");
    const copyReceiveButton =
            document.getElementById("copy-receive-link");
    const stopReceivingButton =
            document.getElementById("stop-receiving");
    const copyNotification =
            document.getElementById("copy-notification");
    const fileActions = document.getElementById("file-actions");
    const selectionStatus = document.getElementById("selection-status");
    const fileActionStatus = document.getElementById("file-action-status");
    const shareSelectedButton = document.getElementById("share-selected");
    const revokeSelectedButton = document.getElementById("revoke-selected");
    const downloadSelectedButton = document.getElementById("download-selected");
    const clearSelectionButton = document.getElementById("clear-selection");
    const selectionHelp = document.getElementById("selection-help");
    const selectAllButton = document.getElementById("select-all");
    const deleteSelectedButton =
            document.getElementById("delete-selected");
    const MAX_FILE_SIZE_BYTES = Number(document.getElementById("upload-limit").content);
    const MAX_FILE_SIZE_LABEL = document.getElementById("upload-limit").dataset.label;

    let uploadBatch = null;
    let lastShareUrl = "";
    let lastSharePath = "";
    let lastShareTokens = new Set();
    let fileActionInProgress = false;
    let downloadRequestCount = 0;
    let lastReceiveUrl = receiveTools.dataset.senderUrl || "";
    let receivingActive = receiveTools.dataset.active === "true";
    let receivingPath = lastReceiveUrl ? new URL(lastReceiveUrl).pathname : "";
    let receiveActionInProgress = false;
    let receiveMutationFinishedAt = 0;
    let receiveExpiryTimer;
    let connectionState = "checking";
    let uploadInProgress = false;
    let notificationTimer;
    let uploadedNotificationTimer;
    let uploadedFileNames = [];
    let receivedNotificationTimer;
    let receivedFileNames = [];
    let fileSyncTimer;
    let fileSyncInProgress = false;
    let fileEvents;

    const connection = new QuickDropConnection({
        url: "/api/status",
        onStatus: applyLiveStatus,
        onConnection: showConnectionState
    });

    if ("EventSource" in window) {
        fileEvents = new EventSource("/events/files");
        fileEvents.addEventListener("connected", () => {
            scheduleAvailableFilesSync();
            loadClips();
            loadHistory();
            connection.refresh();
        });
        fileEvents.addEventListener(
                "files-changed",
                scheduleAvailableFilesSync
        );
        fileEvents.addEventListener("clips-changed", loadClips);
        fileEvents.addEventListener("history-changed", loadHistory);
        fileEvents.addEventListener("device-connected", event => {
            alertUser((event.data || "A device") + " signed in to Quick Drop.", 7000);
            // Pairing codes work once: swap the QR code now instead of at the next 15-second refresh.
            pairingLink = null;
            updateConnectionTools();
            refreshPairing();
        });
        fileEvents.addEventListener(
                "file-received",
                event => queueReceivedFileNotification(event.data)
        );
        fileEvents.addEventListener(
                "file-uploaded",
                event => queueUploadedFileNotification(event.data)
        );
    }

    loadClips();
    // visibilitychange is fired on the document and also reaches window.
    window.addEventListener("visibilitychange", clearUnseenAlerts);
    window.addEventListener("focus", clearUnseenAlerts);

    // Desktop notifications are opt-in; the button only appears while the choice is still open.
    const desktopAlertsButton = document.getElementById("desktop-alerts");
    function updateDesktopAlertsButton() {
        const supported = "Notification" in window;
        desktopAlertsButton.hidden = !supported || Notification.permission !== "default";
    }
    if (desktopAlertsButton) {
        updateDesktopAlertsButton();
        desktopAlertsButton.addEventListener("click", async () => {
            try {
                const choice = await Notification.requestPermission();
                if (choice === "granted") showNotification("Desktop alerts are on for this browser.", 4000);
            } catch (error) {
                // Older browsers use a callback form; the button simply stays available.
            }
            updateDesktopAlertsButton();
        });
    }

    // Image errors do not bubble, so listen during the capture phase.
    filesList.addEventListener("error", event => {
        if (event.target.classList?.contains("file-thumb-img")) showThumbLabel(event.target);
    }, true);
    window.setInterval(scheduleAvailableFilesSync, 30000);
    // Keeps the host's pairing QR code fresh, and replaces it right after a phone uses it.
    if (document.getElementById("quick-connect-qr")) {
        refreshPairing();
        window.setInterval(refreshPairing, 15000);
    }
    window.setInterval(updateFileExpirationLabels, 30000);

    const connectDeviceToggle = document.getElementById("connect-device-toggle");
    const connectDevicePanel = document.getElementById("connect-device");
    connectDeviceToggle?.addEventListener("click", () => {
        const expanded = connectDeviceToggle.getAttribute("aria-expanded") !== "true";
        connectDevicePanel.hidden = !expanded;
        connectDeviceToggle.setAttribute("aria-expanded", String(expanded));
    });

    browseFilesButton.addEventListener("click", () => fileInput.click());
    retryFailedButton.addEventListener("click", () => startUploads([], true));

    startReceivingButton.addEventListener("click", startReceiving);
    copyOwnerButton?.addEventListener("click", copyOwnerLink);
    document.getElementById("copy-quick-address")?.addEventListener("click", copyOwnerLink);

    copyReceiveButton.addEventListener("click", async () => {
        if (lastReceiveUrl && connectionState === "connected") {
            try {
                await copyText(lastReceiveUrl);
                receiveStatus.textContent = "Upload link copied. Send it to the person who will upload files.";
                showNotification("Upload link copied!");
            } catch (error) {
                showNotification("Upload link could not be copied. You can scan its QR code instead.", 5000);
            }
        }
    });

    stopReceivingButton.addEventListener("click", async () => {
        if (!receivingActive || receiveActionInProgress || !window.confirm(
                "Disable this upload link? People with it will no longer be able to send files. Your own devices will stay connected."
        )) {
            return;
        }

        receiveActionInProgress = true;
        clearTimeout(receiveExpiryTimer);
        updateConnectionTools();

        try {
            const response = await fetch("/receive-links", {
                method: "DELETE",
                headers: {"X-CSRF-Token": document.getElementById("csrf-token").content}
            });
            const result = await response.json();

            if (!response.ok) {
                receiveStatus.textContent = result.message;
                return;
            }

            receivingActive = false;
            receivingPath = "";
            receiveStatus.textContent = "Upload link disabled.";
            showNotification("Upload link disabled.");
        } catch (error) {
            receiveStatus.textContent =
                    "The upload link could not be disabled because the "
                    + "server could not be reached.";
        } finally {
            receiveMutationFinishedAt = Date.now();
            receiveActionInProgress = false;
            updateConnectionTools();
            connection.refresh();
        }
    });

    fileInput.addEventListener("change", () => {
        const files = Array.from(fileInput.files);

        if (files.length > 0) {
            startUploads(files);
        }
    });

    ["dragenter", "dragover"].forEach(eventName => {
        dropZone.addEventListener(eventName, event => {
            event.preventDefault();
            dropZone.classList.add("drag-over");
        });
    });

    ["dragleave", "drop"].forEach(eventName => {
        dropZone.addEventListener(eventName, event => {
            event.preventDefault();
            dropZone.classList.remove("drag-over");
        });
    });

    dropZone.addEventListener("drop", event => {
        if (uploadInProgress) {
            uploadStatus.textContent =
                    "Wait for the current uploads to finish.";
            return;
        }

        const files = Array.from(event.dataTransfer.files);

        if (files.length > 0) {
            startUploads(files);
        }
    });

    dropZone.addEventListener("keydown", event => {
        if (event.key === "Enter" || event.key === " ") {
            event.preventDefault();
            fileInput.click();
        }
    });

    uploadForm.addEventListener("submit", event => {
        event.preventDefault();
    });

    filesList.addEventListener("change", updateFileControls);

    document.getElementById("clear-file-search").addEventListener("click", () => {
        if (fileActionInProgress) return;
        fileSearch.value = "";
        updateFileControls();
        fileSearch.focus();
    });
    document.getElementById("retry-connection").addEventListener("click", () => connection.refresh());
    fileSearch.addEventListener("input", updateFileControls);
    fileSort.addEventListener("change", updateFileControls);
    selectAllButton.addEventListener("click", () => {
        if (fileActionInProgress) {
            return;
        }

        const choices = getVisibleFileChoices();
        choices.forEach(choice => choice.checked = true);
        updateFileControls();
    });

    clearSelectionButton.addEventListener("click", clearFileSelection);

    shareSelectedButton.addEventListener("click", () => {
        createShareLink(getSelectedFileChoices());
    });

    downloadSelectedButton.addEventListener("click", () => {
        downloadSelectedFiles(getSelectedFileChoices());
    });

    revokeSelectedButton.addEventListener("click", () => {
        revokeDownloadLinks(getSelectedFileChoices());
    });

    deleteSelectedButton.addEventListener("click", () => {
        deleteFiles(getSelectedFileChoices());
    });

    document.getElementById("close-share").addEventListener("click", () => {
        shareResult.hidden = true;
        shareSelectedButton.focus();
    });

    copyAgainButton.addEventListener("click", async () => {
        if (lastShareUrl && shareBaseUrl && connectionState === "connected") {
            try {
                await copyText(lastShareUrl);
                fileActionStatus.textContent = "Download link copied.";
                shareFeedback.textContent = "Download link copied. Send it to your recipient.";
                showNotification();
            } catch (error) {
                fileActionStatus.textContent = "Copying was blocked; scan the QR code or copy the displayed link.";
                shareFeedback.textContent = fileActionStatus.textContent;
                showNotification("Download link could not be copied. You can scan its QR code instead.", 5000);
            }
        }
    });

    scheduleAvailableFilesSync();
    updateFileControls();
    connection.start();
    window.addEventListener("pagehide", () => {
        connection.stop();
        clearTimeout(receiveExpiryTimer);
    });
    window.addEventListener("pageshow", event => {
        if (event.persisted) connection.start();
    });
