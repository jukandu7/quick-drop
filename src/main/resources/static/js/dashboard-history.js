// Recent activity: what moved through Quick Drop and which device did it.
// Loaded before dashboard.js, which reloads it when the server reports a change.
    const historyDetails = document.getElementById("history-details");
    const historyList = document.getElementById("history-list");
    const historyStatus = document.getElementById("history-status");
    const historyClear = document.getElementById("history-clear");
    const historyIcons = {uploaded: "↑", received: "↓", downloaded: "↗", text: "¶", "signed-in": "●"};
    let historyLoad = null;

    function renderHistory(entries) {
        const items = entries.map(entry => {
            const item = document.createElement("li");
            item.dataset.kind = entry.kind;
            const icon = document.createElement("span");
            icon.className = "history-icon";
            icon.setAttribute("aria-hidden", "true");
            icon.textContent = historyIcons[entry.kind] || "•";
            const body = document.createElement("div");
            body.className = "history-body";
            const title = document.createElement("strong");
            title.textContent = entry.title;
            const detail = document.createElement("small");
            detail.textContent = entry.detail;
            body.append(title, detail);
            const time = document.createElement("time");
            time.setAttribute("datetime", entry.at);
            time.textContent = entry.atLabel;
            item.append(icon, body, time);
            return item;
        });
        historyList.replaceChildren(...items);
        historyList.hidden = items.length === 0;
        historyClear.hidden = items.length === 0;
        historyStatus.textContent = items.length
                ? ""
                : "Nothing yet. Uploads, share-link downloads, text, and sign-ins show up here.";
    }

    // Loads only while the panel is open; opening it loads the latest.
    function loadHistory() {
        if (!historyDetails || !historyDetails.open) return Promise.resolve();
        if (historyLoad) return historyLoad;
        historyLoad = fetch("/api/history", {cache: "no-store", credentials: "same-origin"})
                .then(response => {
                    if (!response.ok) throw new Error("History unavailable");
                    return response.json();
                })
                .then(renderHistory)
                .catch(() => {
                    historyStatus.textContent = "Could not load activity. It updates again on the next change.";
                })
                .finally(() => { historyLoad = null; });
        return historyLoad;
    }

    function clearHistory() {
        if (!window.confirm("Clear the activity list on every device? Your files and text stay.")) return;
        historyClear.disabled = true;
        fetch("/api/history", {
            method: "DELETE",
            credentials: "same-origin",
            headers: {"X-CSRF-Token": document.getElementById("csrf-token").content}
        })
                .then(response => {
                    if (!response.ok) throw new Error("Clear failed");
                    renderHistory([]);
                })
                .catch(() => { historyStatus.textContent = "Could not clear activity. Try again."; })
                .finally(() => { historyClear.disabled = false; });
    }

    if (historyDetails) {
        try {
            historyDetails.open = window.localStorage.getItem("quickdrop.history-open") === "true";
        } catch (unavailable) {
            // Private browsing: the panel starts closed.
        }
        historyDetails.addEventListener("toggle", () => {
            try {
                window.localStorage.setItem("quickdrop.history-open", String(historyDetails.open));
            } catch (unavailable) {
                // Nothing to remember it in; it still works.
            }
            loadHistory();
        });
        historyClear.addEventListener("click", clearHistory);
        loadHistory();
    }
