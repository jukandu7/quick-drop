// Send text and links between owner devices. Loaded before dashboard.js wires up live events.
    const textForm = document.getElementById("text-form");
    const textInput = document.getElementById("text-input");
    const textSendButton = document.getElementById("text-send");
    const textStatus = document.getElementById("text-status");
    const textList = document.getElementById("text-list");
    let textLoad = null;

    function csrfHeader() {
        return {"X-CSRF-Token": document.getElementById("csrf-token").content};
    }

    // Only plain http(s) links become clickable; everything else stays text.
    function linkifiedText(text) {
        const fragment = document.createDocumentFragment();
        const pattern = /https?:\/\/[^\s<>"']+/g;
        let last = 0;
        for (const match of text.matchAll(pattern)) {
            const url = match[0].replace(/[.,;:!?)\]]+$/, "");
            if (match.index > last) fragment.appendChild(document.createTextNode(text.slice(last, match.index)));
            const link = document.createElement("a");
            link.href = url;
            link.textContent = url;
            link.target = "_blank";
            link.rel = "noopener noreferrer";
            fragment.appendChild(link);
            last = match.index + url.length;
        }
        if (last < text.length) fragment.appendChild(document.createTextNode(text.slice(last)));
        return fragment;
    }

    function renderClips(clips) {
        const items = clips.map(clip => {
            const item = document.createElement("li");
            item.dataset.clipId = clip.id;
            const body = document.createElement("p");
            body.className = "text-clip-body";
            body.appendChild(linkifiedText(clip.text));
            const meta = document.createElement("div");
            meta.className = "text-clip-meta";
            const when = document.createElement("small");
            when.textContent = clip.createdLabel;
            const copy = document.createElement("button");
            copy.type = "button";
            copy.textContent = "Copy";
            copy.addEventListener("click", async () => {
                try {
                    await copyText(clip.text);
                    showNotification("Text copied!");
                } catch (error) {
                    showNotification("Could not copy. Select the text and copy it manually.", 4000);
                }
            });
            const remove = document.createElement("button");
            remove.type = "button";
            remove.textContent = "Delete";
            remove.className = "text-clip-delete";
            remove.addEventListener("click", () => deleteClip(clip.id, remove));
            meta.append(when, copy, remove);
            item.append(body, meta);
            return item;
        });
        textList.replaceChildren(...items);
        textList.hidden = items.length === 0;
    }

    function loadClips() {
        if (!textList) return null;
        if (textLoad) return textLoad;
        textLoad = (async () => {
            try {
                const response = await fetch("/api/clips", {cache: "no-store"});
                if (response.ok) renderClips(await response.json());
            } catch (error) {
                // The live connection reloads the list when Quick Drop is back.
            } finally {
                textLoad = null;
            }
        })();
        return textLoad;
    }

    async function sendClip(event) {
        event.preventDefault();
        const text = textInput.value.trim();
        if (!text) {
            textStatus.textContent = "Type or paste something to send.";
            textInput.focus();
            return;
        }
        textSendButton.disabled = true;
        textStatus.textContent = "Sending…";
        try {
            const response = await fetch("/api/clips", {
                method: "POST",
                headers: {"Content-Type": "application/json", ...csrfHeader()},
                body: JSON.stringify({text})
            });
            const result = await response.json().catch(() => ({}));
            if (!response.ok) {
                textStatus.textContent = result.message || "Could not send. Try again.";
                return;
            }
            textInput.value = "";
            textStatus.textContent = "Sent. It's now on your other devices.";
            await loadClips();
        } catch (error) {
            textStatus.textContent = "Could not reach Quick Drop. Your text is still here; try again.";
        } finally {
            textSendButton.disabled = false;
        }
    }

    async function deleteClip(id, button) {
        button.disabled = true;
        try {
            const response = await fetch("/api/clips/" + encodeURIComponent(id), {
                method: "DELETE",
                headers: csrfHeader()
            });
            if (!response.ok && response.status !== 404) throw new Error("delete failed");
            await loadClips();
        } catch (error) {
            button.disabled = false;
            textStatus.textContent = "Could not delete. Try again.";
        }
    }

    // With a mouse or trackpad, Enter sends and Shift+Enter adds a line. Phone keyboards
    // have no Shift key, so on touch-only screens Enter adds a line and the Send button sends.
    function enterSends(event) {
        if (event.key !== "Enter" || event.shiftKey || event.isComposing) return false;
        const media = typeof window !== "undefined" && window.matchMedia;
        return !media || window.matchMedia("(any-pointer: fine)").matches;
    }

    if (textForm) {
        textForm.addEventListener("submit", sendClip);
        textInput.addEventListener("keydown", event => {
            if (enterSends(event)) {
                event.preventDefault();
                textForm.requestSubmit();
            }
        });
    }
