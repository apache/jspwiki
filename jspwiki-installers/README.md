# jspwiki-installers

Builds a `.deb` package (always) and an `.rpm` package (under the `rpm` Maven profile)
that install `JSPWiki.war` for deployment under a Linux distribution's own Tomcat
package, instead of the WAR's own defaults, which fall under the Tomcat install
directory and are not writable by a locked-down service account
([JSPWIKI-1396](https://issues.apache.org/jira/browse/JSPWIKI-1396)).

## What it installs

| Path                                | Purpose |
|--------------------------------------|---------|
| `/usr/share/jspwiki/JSPWiki.war`     | the webapp |
| `/etc/jspwiki/jspwiki-custom.properties` | config (conffile) |
| `/usr/share/doc/jspwiki/tomcat-context-example.xml` | Tomcat `<Context>` fragment |
| `/var/lib/jspwiki`                   | pages, work dir, user/group databases |
| `/var/log/jspwiki`                   | logs |

All of the above (except the WAR itself) are owned `root:jspwiki`, mode 750/640,
with a dedicated `jspwiki` system group created on install. Add the distribution's
Tomcat service account to that group: `usermod -aG jspwiki <tomcat-service-user>`.

The post-install step also best-effort drops the Context fragment into a detected
Tomcat package's own `conf/Catalina/localhost/`, and, for Debian/Ubuntu's `tomcat9`/
`tomcat10` packages, adds a systemd drop-in extending `ReadWritePaths=` so the
unit's own `ProtectSystem=strict` sandboxing (present in those two packages, not
in Fedora/RHEL's) does not block writes to `/var/lib/jspwiki` and `/var/log/jspwiki`.

## Build

```
mvn -pl jspwiki-installers -am package        # .deb only, no native tools needed (jdeb is pure Java)
mvn -pl jspwiki-installers -am -Prpm package  # also builds the .rpm; needs rpmbuild
                                               # (the rpm-build package on Fedora/RHEL,
                                               # or the rpm package on Debian/Ubuntu)
```

## Tested

End to end (install the package, start Tomcat as the distro's own service account,
confirm JSPWiki serves its home page and writes its data files) in Docker containers:

- **`debian:12` + `tomcat10` (Jakarta, Tomcat 10.1): works.** Installed the built
  `.deb`, added `tomcat` to the `jspwiki` group, started Tomcat as that user — the
  wiki came up at `/jspwiki/`, pages/work/user and group databases were created
  under `/var/lib/jspwiki` with the right ownership.
- **`fedora:latest` (Fedora 45) + `tomcat` (Jakarta, Tomcat 10.1.61): works**, the
  same way. Note that this package's `tomcat.service` also carries its own
  `ProtectSystem=strict`/`ReadWritePaths=` sandboxing (same as Debian/Ubuntu's),
  so the systemd drop-in below is needed here too, not just on Debian.
- **`fedora:41` (EOL by the time of this testing) + `tomcat` (javax, Tomcat
  9.0.109): does not and cannot work.** An earlier round of testing used this
  image without checking it was still Fedora's current release; a second opinion
  (thanks!) caught the mistake, and testing against `fedora:latest` instead found
  that Fedora had already moved on. Left here as a cautionary note for future
  testing: always re-check the Fedora release actually in use is current before
  drawing a conclusion like "Fedora can't run this."

Found and fixed along the way, both confirmed by rebuilding and reinstalling:

Found and fixed along the way, each confirmed by rebuilding and reinstalling:

- Current `rpm` (as shipped by Fedora 45) auto-generates a `group(jspwiki)`
  dependency from the package's files being owned by that group, and refuses to
  install unless something provides it — even though the package's own `%pre`
  creates that very group. Fixed by also declaring `<provides><provide>group(jspwiki)</provide></provides>`.
- `rpm-maven-plugin`'s per-`<mapping>` `filemode` is also applied to the directory
  that mapping's files are installed into when no plugin-wide default is relied on
  instead (its `dirmode` field has no public setter, so it cannot be overridden
  per mapping) — directories ended up non-executable (`644`) and unreadable by
  anyone. Fixed by not setting per-mapping `filemode`/`username`/`groupname` on
  the three mappings that carry file sources, relying only on `defaultDirmode`
  (which becomes the 4th, directory-mode argument of the generated spec's
  `%defattr`, the one place this plugin version does expose it).
- The post-install step's plain `cp` of the Context fragment inherits that
  source file's own (restrictive) permission bits, leaving Tomcat's own service
  account unable to read it; fixed with an explicit `chmod 644` after the copy.
- `JSPWiki.war` does not read `/etc/jspwiki/jspwiki-custom.properties` on its own;
  JSPWiki only looks at the `jspwiki.custom.config` servlet context init
  parameter (or Java system property) for a custom properties path — fixed by
  setting it as a `<Parameter>` inside the Tomcat `<Context>` fragment itself,
  which does not require unpacking or modifying the WAR.
