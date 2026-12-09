#!/bin/sh
set -e

# a dedicated group lets any of the several Tomcat packages (tomcat, tomcat9, tomcat10, each
# with their own service account name) write to JSPWiki's data and log directories without
# this package having to guess which one is installed; add that service account to this group
# after install: usermod -aG jspwiki <tomcat-service-user>
getent group jspwiki >/dev/null || groupadd -r jspwiki

exit 0
