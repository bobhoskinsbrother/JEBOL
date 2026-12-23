#!/usr/bin/env python3
"""Write the checksums Gradle requires of the libraries that end up in what JEBOL ships.

Run it after changing the version of one, with that version already in Gradle's
cache. It refuses a library whose copy there is not the one Maven Central
publishes, and changes nothing then.
"""
import hashlib
import sys
import urllib.request
from pathlib import Path

CACHE = Path.home() / ".gradle/caches/modules-2/files-2.1"
CENTRAL = "https://repo1.maven.org/maven2"
PINNED = {
    "io.roastedroot": {"3.54.1.0", "0.1.0"},
    "org.postgresql": {"42.7.15"},
    "org.teavm": {"0.16.0", "0.17.1"},
    "run.endive": {"1.1.0"},
}
BUILDS = ["gradle/verification-metadata.xml", "ios/gradle/verification-metadata.xml"]
HEAD = """<?xml version="1.0" encoding="UTF-8"?>
<verification-metadata xmlns="https://schema.gradle.org/dependency-verification"
                       xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                       xsi:schemaLocation="https://schema.gradle.org/dependency-verification https://schema.gradle.org/dependency-verification/dependency-verification-1.3.xsd">
   <configuration>
      <verify-metadata>false</verify-metadata>
      <verify-signatures>false</verify-signatures>
      <trusted-artifacts>
         <trust file=".*-(sources|javadoc)[.]jar" regex="true"/>
         <trust group="^(?!({groups})$).*$" regex="true"/>
      </trusted-artifacts>
   </configuration>
   <components>
"""
TAIL = """   </components>
</verification-metadata>
"""


def published_sha1(group, module, version, name):
    address = f"{CENTRAL}/{group.replace('.', '/')}/{module}/{version}/{name}.sha1"
    with urllib.request.urlopen(address, timeout=30) as reply:
        return reply.read().decode().split()[0]


def jars_of(group, versions):
    for jar in sorted((CACHE / group).glob("*/*/*/*.jar")):
        module, version = jar.parts[-4], jar.parts[-3]
        if version in versions and not jar.name.endswith(("-sources.jar", "-javadoc.jar")):
            yield module, version, jar


def component(group, module, version, jar):
    held = jar.read_bytes()
    if hashlib.sha1(held).hexdigest() != published_sha1(group, module, version, jar.name):
        sys.exit(f"{jar} is not what Maven Central publishes")
    return f"""      <component group="{group}" name="{module}" version="{version}">
         <artifact name="{jar.name}">
            <sha256 value="{hashlib.sha256(held).hexdigest()}" origin="Maven Central"/>
         </artifact>
      </component>
"""


def write(target, groups):
    components = [component(group, *each) for group in sorted(groups) for each in jars_of(group, groups[group])]
    alternatives = "|".join(group.replace(".", "[.]") for group in sorted(groups))
    target.parent.mkdir(exist_ok=True)
    target.write_text(HEAD.replace("{groups}", alternatives) + "".join(components) + TAIL)
    print(f"{target}: {len(components)} libraries")


for name in BUILDS:
    write(Path(__file__).resolve().parent.parent / name, PINNED)
