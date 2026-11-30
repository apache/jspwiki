#!/bin/sh
set -e

for name in tomcat; do
    unit=
    for unitdir in /usr/lib/systemd/system /etc/systemd/system; do
        if [ -e "$unitdir/$name.service" ]; then
            unit="$unitdir/$name.service"
            break
        fi
    done
    [ -n "$unit" ] || continue

    # best-effort: drop the example Context into Tomcat's own conf directory if it is not
    # already there; otherwise leave the example under /usr/share/doc/jspwiki for the admin
    # to place manually
    tomcat_conf="/etc/$name"
    if [ -d "$tomcat_conf/Catalina" ] && [ ! -e "$tomcat_conf/Catalina/localhost/jspwiki.xml" ]; then
        mkdir -p "$tomcat_conf/Catalina/localhost"
        cp /usr/share/doc/jspwiki/tomcat-context-example.xml "$tomcat_conf/Catalina/localhost/jspwiki.xml"
        chmod 644 "$tomcat_conf/Catalina/localhost/jspwiki.xml"
        echo "jspwiki: installed the Tomcat Context fragment into $tomcat_conf/Catalina/localhost/jspwiki.xml"
    fi

    # harmless if this unit has no filesystem sandboxing; required if it does (systemd ignores
    # ReadWritePaths= when there is no ProtectSystem=)
    dropin_dir="/etc/systemd/system/$name.service.d"
    if [ ! -e "$dropin_dir/jspwiki.conf" ]; then
        mkdir -p "$dropin_dir"
        printf '[Service]\nReadWritePaths=/var/lib/jspwiki /var/log/jspwiki\n' > "$dropin_dir/jspwiki.conf"
        echo "jspwiki: added $dropin_dir/jspwiki.conf so $name.service can write to /var/lib/jspwiki and /var/log/jspwiki"
        echo "jspwiki: run 'systemctl daemon-reload' and restart $name for this to take effect"
    fi
done

if command -v systemctl >/dev/null 2>&1; then
    systemctl daemon-reload || true
fi

exit 0
