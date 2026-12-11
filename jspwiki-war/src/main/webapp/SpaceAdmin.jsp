<%-- 
    Document   : SpaceAdmin
    Created on : Dec 11, 2026, 1:55:27 PM
--%>

<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%--
  Expected request attributes (populated by your JSP / Servlet / Action):
    - mode: "create" or "edit" (defaults to "create")
    - space: SpaceConfig instance when mode="edit" (or null for "create")
    - csrfToken: optional anti-CSRF token string
--%>
<!DOCTYPE html>
<html lang="en">
    <head>
        <meta charset="UTF-8" />
        <title>Space Configuration</title>
        <style>
            :root {
                --bg: #f6f8fa;
                --surface: #ffffff;
                --border: #d0d7de;
                --text: #1f2328;
                --muted: #57606a;
                --accent: #0969da;
                --accent-hover: #0550ae;
                --danger: #cf222e;
                --badge-bg: #eef2f6;
            }
            * {
                box-sizing: border-box;
            }
            body {
                margin: 0;
                font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                background: var(--bg);
                color: var(--text);
                line-height: 1.45;
            }
            .space-admin-wrap {
                max-width: 980px;
                margin: 2rem auto;
                padding: 0 1rem 3rem;
            }
            .page-header {
                display: flex;
                justify-content: space-between;
                align-items: center;
                margin-bottom: 1.5rem;
                gap: 1rem;
            }
            .page-header h1 {
                margin: 0;
                font-size: 1.5rem;
            }
            .subtitle {
                color: var(--muted);
                font-size: 0.9rem;
                margin-top: 0.25rem;
            }
            .card {
                background: var(--surface);
                border: 1px solid var(--border);
                border-radius: 8px;
                padding: 1.25rem 1.5rem;
                margin-bottom: 1.25rem;
            }
            .card h2 {
                margin: 0 0 1rem;
                font-size: 1.1rem;
                border-bottom: 1px solid var(--border);
                padding-bottom: 0.5rem;
            }
            .grid-2 {
                display: grid;
                grid-template-columns: repeat(auto-fit, minmax(260px, 1fr));
                gap: 1rem;
            }
            .field {
                margin-bottom: 1rem;
            }
            .field label {
                display: block;
                font-weight: 600;
                font-size: 0.875rem;
                margin-bottom: 0.35rem;
            }
            .field .hint {
                display: block;
                font-size: 0.78rem;
                color: var(--muted);
                margin-top: 0.25rem;
            }
            input[type="text"],
            select,
            textarea {
                width: 100%;
                padding: 0.5rem 0.65rem;
                border: 1px solid var(--border);
                border-radius: 6px;
                font-size: 0.9rem;
                color: var(--text);
                background: #fff;
            }
            input[readonly] {
                background: var(--badge-bg);
                color: var(--muted);
            }
            textarea {
                min-height: 76px;
                resize: vertical;
            }
            .checkbox-row {
                display: flex;
                align-items: center;
                gap: 0.5rem;
                padding-top: 0.4rem;
            }
            .checkbox-row label {
                margin: 0;
                font-weight: 500;
            }
            table.perm-table {
                width: 100%;
                border-collapse: collapse;
                font-size: 0.875rem;
            }
            table.perm-table th,
            table.perm-table td {
                border: 1px solid var(--border);
                padding: 0.5rem;
                text-align: left;
                vertical-align: top;
            }
            table.perm-table th {
                background: var(--badge-bg);
                font-weight: 600;
            }
            table.perm-table input[type="text"] {
                padding: 0.35rem 0.5rem;
                font-size: 0.82rem;
            }
            .action-badge {
                display: inline-block;
                font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
                background: var(--badge-bg);
                padding: 0.15rem 0.4rem;
                border-radius: 4px;
                font-size: 0.82rem;
            }
            .attr-row {
                display: grid;
                grid-template-columns: 1fr 1.5fr auto;
                gap: 0.5rem;
                margin-bottom: 0.5rem;
                align-items: center;
            }
            .btn {
                display: inline-flex;
                align-items: center;
                gap: 0.35rem;
                padding: 0.5rem 0.95rem;
                border-radius: 6px;
                border: 1px solid var(--border);
                background: var(--surface);
                color: var(--text);
                font-size: 0.875rem;
                font-weight: 600;
                cursor: pointer;
                text-decoration: none;
            }
            .btn:hover {
                background: var(--badge-bg);
            }
            .btn-primary {
                background: var(--accent);
                border-color: var(--accent);
                color: #fff;
            }
            .btn-primary:hover {
                background: var(--accent-hover);
                border-color: var(--accent-hover);
            }
            .btn-danger-ghost {
                color: var(--danger);
                border-color: transparent;
                background: transparent;
                padding: 0.35rem 0.5rem;
            }
            .btn-danger-ghost:hover {
                background: #fff1f2;
            }
            .form-actions {
                display: flex;
                justify-content: flex-end;
                gap: 0.75rem;
                margin-top: 1.25rem;
            }
            .alert {
                padding: 0.75rem 1rem;
                border-radius: 6px;
                margin-bottom: 1rem;
                font-size: 0.875rem;
                display: none;
            }
            .alert-error {
                background: #ffebe9;
                border: 1px solid #ff8182;
                color: #82071e;
            }
            .alert-success {
                background: #dafbe1;
                border: 1px solid #4ac26b;
                color: #116329;
            }
        </style>
    </head>
    <body>
        <div class="space-admin-wrap">
            <div class="page-header">
                <div>
                    <h1 id="pageTitle">Create Space</h1>
                    <div class="subtitle" id="pageSubtitle">Configure namespace metadata, ACL mode, permissions, and custom attributes.</div>
                </div>
                <a class="btn" href="Spaces.jsp">Back to Spaces</a>
            </div>

            <div id="feedbackAlert" class="alert" role="alert"></div>

            <form id="spaceConfigForm" method="post" action="SpaceAdmin.jsp">
                <input type="hidden" id="mode" name="mode" value="${empty mode ? 'create' : mode}" />
                <input type="hidden" id="schemaVersion" name="schemaVersion" value="1" />
                <c:if test="${not empty csrfToken}">
                    <input type="hidden" name="csrfToken" value="${csrfToken}" />
                </c:if>

                <!-- 1. General Metadata -->
                <section class="card">
                    <h2>General Details</h2>
                    <div class="grid-2">
                        <div class="field">
                            <label for="spaceName">Display Name *</label>
                            <input type="text" id="spaceName" name="name" required maxlength="120"
                                   placeholder="e.g., Engineering" value="${space.name}" />
                            <span class="hint">Human-readable title shown in space lists and headers.</span>
                        </div>

                        <div class="field">
                            <label for="spaceKey">Space Key *</label>
                            <input type="text" id="spaceKey" name="key" required maxlength="64"
                                   pattern="[A-Za-z0-9_-]+" placeholder="e.g., engineering" value="${space.key}" />
                            <span class="hint">URL &amp; directory identifier (letters, numbers, hyphens, underscores).</span>
                        </div>
                    </div>

                    <div class="field">
                        <label for="description">Description</label>
                        <textarea id="description" name="description" maxlength="500"
                                  placeholder="Purpose, scope, or guidelines for this space...">${space.description}</textarea>
                    </div>

                    <div class="grid-2">
                        <div class="field">
                            <label for="defaultPage">Default Landing Page</label>
                            <input type="text" id="defaultPage" name="defaultPage" maxlength="128"
                                   placeholder="Main" value="${empty space.defaultPage ? 'Main' : space.defaultPage}" />
                            <span class="hint">Page opened when navigating to the root of this space.</span>
                        </div>

                        <div class="field">
                            <label for="defaultLocale">Default Locale</label>
                            <input type="text" id="defaultLocale" name="defaultLocale" maxlength="16"
                                   placeholder="e.g., en or en-US" value="${space.defaultLocale}" />
                            <span class="hint">Optional default language tag for pages in this space.</span>
                        </div>
                    </div>

                    <div class="field">
                        <div class="checkbox-row">
                            <input type="checkbox" id="archived" name="archived" ${space.archived ? 'checked' : ''} />
                            <label for="archived">Archived (read-only / hidden from active space pickers by default)</label>
                        </div>
                    </div>
                </section>

                <!-- 2. Access Control & Permissions -->
                <section class="card">
                    <h2>Access Control</h2>
                    <div class="field" style="max-width: 420px;">
                        <label for="aclMode">ACL Evaluation Mode</label>
                        <select id="aclMode" name="aclMode">
                            <option value="INHERIT_OR_FALLBACK" ${space.aclMode == 'INHERIT_OR_FALLBACK' ? 'selected' : ''}>
                                INHERIT_OR_FALLBACK — Use space permissions when page has no ACL
                            </option>
                            <option value="OVERRIDE" ${space.aclMode == 'OVERRIDE' ? 'selected' : ''}>
                                OVERRIDE — Space permissions govern pages in this space
                            </option>
                            <option value="RESTRICT_ONLY" ${space.aclMode == 'RESTRICT_ONLY' ? 'selected' : ''}>
                                RESTRICT_ONLY — Require both space access and page ACL access
                            </option>
                        </select>
                        <span class="hint">Controls how space permissions interact with page-level ACLs.</span>
                    </div>

                    <div class="field" style="margin-bottom: 0;">
                        <label>Space Action Permissions</label>
                        <span class="hint" style="margin-bottom: 0.5rem;">
                            Enter comma-separated names for each principal type (e.g., <code>Authenticated</code>, <code>EngTeam</code>, <code>alice</code>).
                        </span>
                        <table class="perm-table" id="permissionsTable">
                            <thead>
                                <tr>
                                    <th style="width: 150px;">Action</th>
                                    <th>Roles</th>
                                    <th>Groups</th>
                                    <th>Users</th>
                                </tr>
                            </thead>
                            <tbody id="permissionsBody">
                                <!-- Populated via JS for clean serialization & hydration -->
                            </tbody>
                        </table>
                    </div>
                </section>

                <!-- 3. Custom Attributes -->
                <section class="card">
                    <h2>Custom Attributes</h2>
                    <div class="field" style="margin-bottom: 0.5rem;">
                        <span class="hint">Optional key-value metadata stored in <code>space.json</code> under <code>attributes</code>.</span>
                    </div>
                    <div id="attributesContainer"></div>
                    <button type="button" class="btn" id="addAttributeBtn">+ Add Attribute</button>
                </section>

                <div class="form-actions">
                    <a class="btn" href="Spaces.jsp">Cancel</a>
                    <button type="submit" class="btn btn-primary" id="submitBtn">Save Space</button>
                </div>
            </form>
        </div>

        <script>
            (function () {
                const ACTIONS = ["view", "edit", "createPage", "deletePage", "upload", "admin"];

                // Initial data hook: replace or hydrate from server-rendered JSON if desired
                const initialConfig = window.__INITIAL_SPACE_CONFIG__ || null;
                const modeInput = document.getElementById("mode");
                const isEdit = (modeInput.value === "edit") || Boolean(initialConfig && initialConfig.key);

                const nameInput = document.getElementById("spaceName");
                const keyInput = document.getElementById("spaceKey");
                const pageTitle = document.getElementById("pageTitle");
                const pageSubtitle = document.getElementById("pageSubtitle");
                const submitBtn = document.getElementById("submitBtn");
                const permsBody = document.getElementById("permissionsBody");
                const attrsContainer = document.getElementById("attributesContainer");
                const feedbackAlert = document.getElementById("feedbackAlert");

                let keyManuallyEdited = false;

                if (isEdit) {
                    modeInput.value = "edit";
                    pageTitle.textContent = "Edit Space" + (keyInput.value ? " (" + keyInput.value + ")" : "");
                    pageSubtitle.textContent = "Update space metadata, ACL evaluation mode, and permission grants.";
                    submitBtn.textContent = "Update Space";
                    keyInput.readOnly = true;
                } else {
                    pageTitle.textContent = "Create Space";
                    submitBtn.textContent = "Create Space";
                }

                // Auto-generate slug key from display name in create mode unless edited manually
                nameInput.addEventListener("input", () => {
                    if (isEdit || keyManuallyEdited)
                        return;
                    const slug = nameInput.value
                            .trim()
                            .toLowerCase()
                            .replace(/[^a-z0-9_-]+/g, "-")
                            .replace(/^-+|-+$/g, "")
                            .slice(0, 64);
                    keyInput.value = slug;
                });

                keyInput.addEventListener("input", () => {
                    if (!isEdit)
                        keyManuallyEdited = true;
                });

                function joinList(arr) {
                    return Array.isArray(arr) ? arr.join(", ") : "";
                }

                function splitCsv(val) {
                    if (!val)
                        return [];
                    return val
                            .split(",")
                            .map(s => s.trim())
                            .filter(Boolean);
                }

                function renderPermissionsTable(permsObj) {
                    const perms = permsObj || {};
                    permsBody.innerHTML = "";

                    ACTIONS.forEach(action => {
                        const grant = perms[action] || {};
                        const tr = document.createElement("tr");
                        tr.dataset.action = action;

                        const actionTd = document.createElement("td");
                        const badge = document.createElement("span");
                        badge.className = "action-badge";
                        badge.textContent = action;
                        actionTd.appendChild(badge);
                        tr.appendChild(actionTd);

                        tr.appendChild(createPermInputCell("perm-roles", joinList(grant.roles), "Authenticated"));
                        tr.appendChild(createPermInputCell("perm-groups", joinList(grant.groups), "GroupA, GroupB"));
                        tr.appendChild(createPermInputCell("perm-users", joinList(grant.users), "user1, user2"));

                        permsBody.appendChild(tr);
                    });
                }

                function createPermInputCell(className, value, placeholder) {
                    const td = document.createElement("td");
                    const input = document.createElement("input");
                    input.type = "text";
                    input.className = className;
                    input.value = value || "";
                    input.placeholder = placeholder;
                    td.appendChild(input);
                    return td;
                }

                function addAttributeRow(k = "", v = "") {
                    const row = document.createElement("div");
                    row.className = "attr-row";
                    row.innerHTML = `
              <input type="text" class="attr-key" placeholder="Attribute key (e.g., theme)" value="\${escapeAttr(k)}" />
              <input type="text" class="attr-val" placeholder="Value (e.g., dark or true)" value="\${escapeAttr(v)}" />
              <button type="button" class="btn btn-danger-ghost attr-remove" title="Remove attribute">Remove</button>
            `;
                    row.querySelector(".attr-remove").addEventListener("click", () => row.remove());
                    attrsContainer.appendChild(row);
                }

                function escapeAttr(str) {
                    return String(str || "")
                            .replace(/&/g, "&amp;")
                            .replace(/"/g, "&quot;")
                            .replace(/</g, "&lt;")
                            .replace(/>/g, "&gt;");
                }

                function parseScalarValue(raw) {
                    const trimmed = raw.trim();
                    if (trimmed === "true")
                        return true;
                    if (trimmed === "false")
                        return false;
                    if (/^-?\d+$/.test(trimmed))
                        return Number(trimmed);
                    return raw;
                }

                function buildPayload() {
                    const permissions = {};
                    permsBody.querySelectorAll("tr").forEach(tr => {
                        const action = tr.dataset.action;
                        permissions[action] = {
                            roles: splitCsv(tr.querySelector(".perm-roles").value),
                            groups: splitCsv(tr.querySelector(".perm-groups").value),
                            users: splitCsv(tr.querySelector(".perm-users").value)
                        };
                    });

                    const attributes = {};
                    attrsContainer.querySelectorAll(".attr-row").forEach(row => {
                        const k = row.querySelector(".attr-key").value.trim();
                        const rawVal = row.querySelector(".attr-val").value;
                        if (k) {
                            attributes[k] = parseScalarValue(rawVal);
                        }
                    });

                    return {
                        schemaVersion: Number(document.getElementById("schemaVersion").value || 1),
                        key: keyInput.value.trim(),
                        name: nameInput.value.trim(),
                        description: document.getElementById("description").value.trim(),
                        defaultPage: document.getElementById("defaultPage").value.trim() || "Main",
                        defaultLocale: document.getElementById("defaultLocale").value.trim() || null,
                        archived: document.getElementById("archived").checked,
                        aclMode: document.getElementById("aclMode").value,
                        permissions,
                        attributes
                    };
                }

                function showAlert(type, message) {
                    feedbackAlert.className = "alert alert-" + type;
                    feedbackAlert.textContent = message;
                    feedbackAlert.style.display = "block";
                    feedbackAlert.scrollIntoView({behavior: "smooth", block: "nearest"});
                }

                document.getElementById("addAttributeBtn").addEventListener("click", () => addAttributeRow("", ""));

                // Hydrate initial state
                renderPermissionsTable(initialConfig && initialConfig.permissions);
                if (initialConfig && initialConfig.attributes) {
                    Object.entries(initialConfig.attributes).forEach(([k, v]) => {
                        addAttributeRow(k, v == null ? "" : String(v));
                    });
                }

                document.getElementById("spaceConfigForm").addEventListener("submit", async (e) => {
                    e.preventDefault();
                    feedbackAlert.style.display = "none";

                    const key = keyInput.value.trim();
                    const name = nameInput.value.trim();

                    if (!name) {
                        showAlert("error", "Display name is required.");
                        nameInput.focus();
                        return;
                    }
                    if (!/^[A-Za-z0-9_-]{1,64}$/.test(key)) {
                        showAlert("error", "Space key must be 1–64 characters using letters, numbers, hyphens, or underscores.");
                        keyInput.focus();
                        return;
                    }

                    const payload = buildPayload();

                    try {
                        const resp = await fetch(e.target.action, {
                            method: "POST",
                            headers: {
                                "Content-Type": "application/json",
                                "X-Space-Mode": modeInput.value
                            },
                            body: JSON.stringify(payload)
                        });

                        if (!resp.ok) {
                            const errText = await resp.text();
                            throw new Error(errText || ("Request failed with status " + resp.status));
                        }

                        const data = await resp.json().catch(() => ({}));
                        showAlert("success", data.message || (isEdit ? "Space updated." : "Space created."));

                        if (!isEdit && data.redirectUrl) {
                            window.location.assign(data.redirectUrl);
                        }
                    } catch (err) {
                        showAlert("error", err.message || "Failed to save space configuration.");
                    }
                });
            })();
        </script>
    </body>
</html>