#!/bin/sh
set -e

# $1 is the number of package versions left installed after this operation: 0 means this was
# the final removal, not an upgrade (where the new version's own postinst already ran and a
# new one's data/group should be left alone).
if [ "$1" -eq 0 ]; then
    getent group jspwiki >/dev/null && groupdel jspwiki || true
    rm -rf /var/lib/jspwiki /var/log/jspwiki

    # undo the best-effort drops from postinst: the systemd ReadWritePaths= drop-in and the
    # copied Context fragment, for whichever of tomcat9/tomcat10/tomcat is present
    for name in tomcat9 tomcat10 tomcat; do
        rm -f "/etc/systemd/system/$name.service.d/jspwiki.conf"
        rmdir "/etc/systemd/system/$name.service.d" 2>/dev/null || true
        rm -f "/etc/$name/Catalina/localhost/jspwiki.xml"
    done

    if command -v systemctl >/dev/null 2>&1; then
        systemctl daemon-reload || true
    fi
fi

exit 0
