<%--
    Licensed to the Apache Software Foundation (ASF) under one
    or more contributor license agreements.  See the NOTICE file
    distributed with this work for additional information
    regarding copyright ownership.  The ASF licenses this file
    to you under the Apache License, Version 2.0 (the
    "License"); you may not use this file except in compliance
    with the License.  You may obtain a copy of the License at

       http://www.apache.org/licenses/LICENSE-2.0

    Unless required by applicable law or agreed to in writing,
    software distributed under the License is distributed on an
    "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
    KIND, either express or implied.  See the License for the
    specific language governing permissions and limitations
    under the License.
--%>

<%@ taglib uri="http://jspwiki.apache.org/tags" prefix="wiki" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fmt" uri="jakarta.tags.fmt" %>
<%@ page import="org.apache.wiki.*" %>
<fmt:setLocale value="${prefs.Language}" />
<fmt:setBundle basename="templates.default"/>
<!doctype html>
<html lang="<c:out value='${prefs.Language}' default='en'/>" name="top">
    <head>

        <title>
            <fmt:message key="view.title.view">
                <fmt:param><wiki:Variable var="ApplicationName" default="Apache JSPWiki" /></fmt:param>
                <fmt:param><wiki:PageName /></fmt:param>
            </fmt:message>
        </title>
        <wiki:Include page="commonheader.jsp"/>
        <wiki:CheckVersion mode="notlatest">
            <meta name="robots" content="noindex,nofollow" />
        </wiki:CheckVersion>
        <wiki:CheckRequestContext context="diff|info">
            <meta name="robots" content="noindex,nofollow" />
        </wiki:CheckRequestContext>
        <wiki:CheckRequestContext context="!view">
            <meta name="robots" content="noindex,follow" />
        </wiki:CheckRequestContext>
    </head>

    <body class="context-<wiki:Variable var='requestcontext' default='' />">

        <div class="container${prefs.Layout=='fixed' ? ' ' : '-fluid ' } ${prefs.Orientation} fixed-header">

            <wiki:Include page="Header.jsp" />

            <c:set var="sidebarState"><wiki:Variable var="sidebar" default="${prefs.Sidebar}" /></c:set>
            <c:set var="sidebarCookie" value="Sidebar" />
            <wiki:CheckRequestContext context='login|prefs|createGroup|viewGroup|conflict'>
                <c:set var="sidebarState" value="" />
                <c:set var="sidebarCookie" value="" />
            </wiki:CheckRequestContext>

            <div class="content ${sidebarState}" data-toggle="li#menu"
                 data-toggle-pref="${sidebarCookie}" >
                <div class="page" role="main">
                    <%
                        final String backToSpacesUrl = (String) request.getAttribute("backToSpacesUrl");
                        final String formActionUrl = request.getContextPath() + "/SpaceAdmin.jsp";
                    %>
                    <div class="page-content">
                        <div class="space-admin-header">
                            <div>
                                <h1 id="pageTitle">${spaceAdminMode == 'edit' ? 'Edit Space' : 'Create Space'}</h1>
                                <p class="text-muted" id="pageSubtitle">
                                    Configure namespace metadata, ACL mode, permissions, and custom attributes.
                                </p>
                            </div>
                            <div>
                                <a class="btn btn-default" id="backToSpacesLink"
                                   href="<%= backToSpacesUrl != null ? backToSpacesUrl : (request.getContextPath() + "/Spaces.jsp")%>">
                                    Back to Spaces
                                </a>
                            </div>
                        </div>

                        <div id="feedbackAlert" class="alert alert-danger" role="alert"
                             style="${empty spaceAdminError ? 'display:none;' : ''}">
                            <c:out value="${spaceAdminError}" />
                        </div>

                        <form id="spaceConfigForm" method="post" action="<%= formActionUrl%>" class="form-horizontal">
                            <input type="hidden" id="mode" name="mode" value="${empty spaceAdminMode ? 'create' : spaceAdminMode}" />
                            <input type="hidden" id="schemaVersion" name="schemaVersion" value="1" />

                            <div class="panel panel-default">
                                <div class="panel-heading"><strong>General Details</strong></div>
                                <div class="panel-body">
                                    <div class="form-group">
                                        <label for="spaceName" class="control-label">Display Name</label>
                                        <input type="text" id="spaceName" name="name" class="form-control" required maxlength="120"
                                               value="<c:out value='${spaceConfig.name}' />" />
                                    </div>

                                    <div class="form-group">
                                        <label for="spaceKey" class="control-label">Space Key</label>
                                        <input type="text" id="spaceKey" name="key" class="form-control" required maxlength="64"
                                               pattern="[A-Za-z0-9_-]+" value="<c:out value='${spaceConfig.key}' />" />
                                    </div>

                                    <div class="form-group">
                                        <label for="description" class="control-label">Description</label>
                                        <textarea id="description" name="description" class="form-control" rows="3" maxlength="500"><c:out value="${spaceConfig.description}" /></textarea>
                                    </div>

                                    <div class="form-group">
                                        <label for="defaultPage" class="control-label">Default Landing Page</label>
                                        <input type="text" id="defaultPage" name="defaultPage" class="form-control" maxlength="128"
                                               value="<c:out value='${empty spaceConfig.defaultPage ? "Main" : spaceConfig.defaultPage}' />" />
                                    </div>

                                    <div class="form-group">
                                        <label for="defaultLocale" class="control-label">Default Locale</label>
                                        <input type="text" id="defaultLocale" name="defaultLocale" class="form-control" maxlength="16"
                                               value="<c:out value='${spaceConfig.defaultLocale}' />" />
                                    </div>

                                    <div class="checkbox">
                                        <label>
                                            <input type="checkbox" id="archived" name="archived" ${spaceConfig.archived ? 'checked' : ''} />
                                            Archived
                                        </label>
                                    </div>
                                </div>
                            </div>

                            <div class="panel panel-default">
                                <div class="panel-heading"><strong>Access Control</strong></div>
                                <div class="panel-body">
                                    <div class="form-group">
                                        <label for="aclMode" class="control-label">ACL Evaluation Mode</label>
                                        <select id="aclMode" name="aclMode" class="form-control">
                                            <option value="INHERIT_OR_FALLBACK" ${spaceConfig.aclMode == 'INHERIT_OR_FALLBACK' ? 'selected' : ''}>INHERIT_OR_FALLBACK</option>
                                            <option value="OVERRIDE" ${spaceConfig.aclMode == 'OVERRIDE' ? 'selected' : ''}>OVERRIDE</option>
                                            <option value="RESTRICT_ONLY" ${spaceConfig.aclMode == 'RESTRICT_ONLY' ? 'selected' : ''}>RESTRICT_ONLY</option>
                                        </select>
                                    </div>

                                    <table class="table table-bordered" id="permissionsTable">
                                        <thead>
                                            <tr>
                                                <th>Action</th>
                                                <th>Roles</th>
                                                <th>Groups</th>
                                                <th>Users</th>
                                            </tr>
                                        </thead>
                                        <tbody id="permissionsBody"></tbody>
                                    </table>
                                </div>
                            </div>

                            <div class="panel panel-default">
                                <div class="panel-heading"><strong>Custom Attributes</strong></div>
                                <div class="panel-body">
                                    <div id="attributesContainer"></div>
                                    <button type="button" class="btn btn-default" id="addAttributeBtn">+ Add Attribute</button>
                                </div>
                            </div>

                            <div class="form-group">
                                <a class="btn btn-default" href="<%= backToSpacesUrl != null ? backToSpacesUrl : (request.getContextPath() + "/Spaces.jsp")%>">
                                    Back to Spaces
                                </a>
                                <button type="submit" class="btn btn-primary" id="submitBtn">
                                    ${spaceAdminMode == 'edit' ? 'Update Space' : 'Create Space'}
                                </button>
                            </div>
                        </form>
                    </div>
                </div>
                <wiki:Include page="Sidebar.jsp"/>
            </div>
            <wiki:Include page="Footer.jsp" />

        </div>

    </body>
</html>
<script>
    (function () {
        const ACTIONS = ["view", "edit", "createPage", "deletePage", "upload", "admin"];
        const modeInput = document.getElementById("mode");
        const isEdit = modeInput.value === "edit";
        const keyInput = document.getElementById("spaceKey");
        const nameInput = document.getElementById("spaceName");
        const permsBody = document.getElementById("permissionsBody");
        const attrsContainer = document.getElementById("attributesContainer");
        const feedbackAlert = document.getElementById("feedbackAlert");

        if (isEdit) {
            keyInput.readOnly = true;
        }

        function splitCsv(val) {
            return val ? val.split(",").map(s => s.trim()).filter(Boolean) : [];
        }

        function makeInput(className, val, placeholder) {
            const inp = document.createElement("input");
            inp.type = "text";
            inp.className = "form-control " + className;
            inp.value = val || "";
            if (placeholder)
                inp.placeholder = placeholder;
            return inp;
        }

        function renderPermissionsTable() {
            permsBody.innerHTML = "";
            ACTIONS.forEach(action => {
                const tr = document.createElement("tr");
                tr.dataset.action = action;

                const tdAction = document.createElement("td");
                const code = document.createElement("code");
                code.textContent = action;
                tdAction.appendChild(code);

                const tdRoles = document.createElement("td");
                tdRoles.appendChild(makeInput("perm-roles", "", "Authenticated"));

                const tdGroups = document.createElement("td");
                tdGroups.appendChild(makeInput("perm-groups", "", "GroupA, GroupB"));

                const tdUsers = document.createElement("td");
                tdUsers.appendChild(makeInput("perm-users", "", "user1, user2"));

                tr.append(tdAction, tdRoles, tdGroups, tdUsers);
                permsBody.appendChild(tr);
            });
        }

        function addAttributeRow(k, v) {
            const row = document.createElement("div");
            row.className = "input-group";
            row.style.marginBottom = "0.5rem";

            const kInput = makeInput("attr-key", k, "Attribute key");
            const vInput = makeInput("attr-val", v, "Attribute value");
            const rmBtn = document.createElement("button");
            rmBtn.type = "button";
            rmBtn.className = "btn btn-default";
            rmBtn.textContent = "Remove";
            rmBtn.addEventListener("click", () => row.remove());

            row.append(kInput, vInput, rmBtn);
            attrsContainer.appendChild(row);
        }

        function buildPayload() {
            const permissions = {};
            permsBody.querySelectorAll("tr").forEach(tr => {
                permissions[tr.dataset.action] = {
                    roles: splitCsv(tr.querySelector(".perm-roles").value),
                    groups: splitCsv(tr.querySelector(".perm-groups").value),
                    users: splitCsv(tr.querySelector(".perm-users").value)
                };
            });

            const attributes = {};
            attrsContainer.querySelectorAll(".input-group").forEach(row => {
                const k = row.querySelector(".attr-key").value.trim();
                if (k) {
                    attributes[k] = row.querySelector(".attr-val").value;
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

        function showError(msg) {
            feedbackAlert.textContent = msg;
            feedbackAlert.style.display = "block";
        }

        document.getElementById("addAttributeBtn").addEventListener("click", () => addAttributeRow("", ""));
        renderPermissionsTable();

        document.getElementById("spaceConfigForm").addEventListener("submit", function (e) {
            e.preventDefault();
            feedbackAlert.style.display = "none";

            const payload = buildPayload();
            const csrfToken = (window.Wiki && window.Wiki.CsrfProtection) ? window.Wiki.CsrfProtection : "";
            const body =
                    "X-XSRF-TOKEN=" + encodeURIComponent(csrfToken) +
                    "&mode=" + encodeURIComponent(modeInput.value) +
                    "&params=" + encodeURIComponent(JSON.stringify(payload));

            fetch(e.target.action, {
                method: "POST",
                credentials: "same-origin",
                headers: {
                    "Content-Type": "application/x-www-form-urlencoded;charset=UTF-8"
                },
                body
            }).then(async resp => {
                const text = await resp.text();
                if (!resp.ok) {
                    showError(text || ("Save failed with HTTP " + resp.status));
                    return;
                }
                window.location.assign("<%= backToSpacesUrl != null ? backToSpacesUrl : (request.getContextPath() + "/Spaces.jsp")%>");
            }).catch(err => {
                showError(err.message || "Network error saving space.");
            });
        });
    })();
</script>