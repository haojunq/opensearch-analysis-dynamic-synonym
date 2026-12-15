#!/usr/bin/env python3
"""Check ZIP metadata: range ZIP for 3.4+, exact ZIPs for legacy 3.0-3.3 hosts."""
from pathlib import Path
from io import BytesIO
import argparse
import re
import xml.etree.ElementTree as ET
from zipfile import ZipFile

MAJOR = "3"
JAVA_VERSION = "21"
JAVA_BYTECODE = 65
DEFAULT_VERSION = "3.10.1"
RANGE = '{"opensearch":"^3.4.0"}'
LEGACY = {"3.0.0", "3.1.0", "3.2.0", "3.3.0", "3.3.1", "3.3.2",
           "3.4.0", "3.5.0", "3.6.0", "3.7.0", "3.8.0", "3.9.0", "3.10.0"}

root = Path(__file__).resolve().parents[1]
ns = {"m": "http://maven.apache.org/POM/4.0.0"}
pom = ET.parse(root / "pom.xml").getroot()
default_version = pom.find("m:properties/m:revision", ns).text
parser = argparse.ArgumentParser()
parser.add_argument("--version", default=default_version)
parser.add_argument("--exact", action="store_true", help="validate a legacy exact-version ZIP")
args = parser.parse_args()
version = args.version
assert re.fullmatch(r"3\.\d+\.\d+", version), f"Not a 3.x version: {version}"
if args.exact:
    assert version in LEGACY, f"Not a legacy exact ZIP version: {version}"
    host_key, host_value = "opensearch.version", version
else:
    assert tuple(int(p) for p in version.split(".")) >= (3, 4, 0), \
        "Range ZIP requires host 3.4.0 or newer; use --exact for legacy hosts"
    host_key, host_value = "dependencies", RANGE

archive = root / f"target/releases/opensearch-analysis-dynamic-synonym-{version}.zip"
with ZipFile(archive) as package:
    names = package.namelist()
    assert len(names) == len(set(names)), "Duplicate ZIP entries"
    assert all("/" not in name for name in names), "Plugin contents must be at ZIP root"
    required = {"plugin-descriptor.properties", "plugin-security.policy", "LICENSE", "NOTICE",
                f"opensearch-analysis-dynamic-synonym-{version}.jar"}
    assert required <= set(names), f"Missing entries: {required - set(names)}"
    assert "entitlement-policy.yaml" not in names, "ES entitlements do not apply to OpenSearch"
    properties = dict(line.split("=", 1) for line in package.read("plugin-descriptor.properties").decode().splitlines()
                      if line.strip() and not line.lstrip().startswith("#") and "=" in line)
    expected = {"name": "analysis-dynamic-synonym", "version": version,
                "java.version": JAVA_VERSION,
                "classname": "com.bellszhu.elasticsearch.plugin.DynamicSynonymPlugin",
                host_key: host_value}
    for key, value in expected.items():
        assert properties[key] == value, f"Unexpected {key}: {properties[key]}"
    assert ("dependencies" in properties) == (not args.exact), "Wrong descriptor mode"
    assert not any("${" in value for value in properties.values()), "Unresolved property"
    policy = package.read("plugin-security.policy").decode()
    assert 'java.net.SocketPermission' in policy and '"connect"' in policy, "Missing outbound network permission"
    for dependency in ("httpclient5-", "httpcore5-"):
        assert any(name.startswith(dependency) for name in names), f"Missing {dependency}"
    for name in names:
        assert not re.match(r"(?:opensearch-\d|lucene-|log4j-|junit-|hamcrest-)", name), name
    with ZipFile(BytesIO(package.read(f"opensearch-analysis-dynamic-synonym-{version}.jar"))) as project:
        classes = 0
        for name in project.namelist():
            if name.endswith(".class"):
                classes += 1
                assert int.from_bytes(project.read(name)[6:8], "big") == JAVA_BYTECODE, f"Unexpected bytecode: {name}"
    assert classes > 0, f"No classes in project JAR: {archive.name}"
mode = "exact" if args.exact else "range"
print(f"Verified {archive.name}: OpenSearch 3.x {mode} via {host_key}, Java {JAVA_VERSION}")
docker = (root / "Dockerfile").read_text()
assert f"ARG OS_VERSION={default_version}" in docker and "opensearchproject/opensearch:${OS_VERSION}" in docker
assert "eclipse-temurin-21" in docker, "Docker must compile with JDK 21"
assert "plugins/analysis-dynamic-synonym/" in docker, "Docker plugin directory must match descriptor name"
package_docker = (root / "Dockerfile.package").read_text()
assert f"ARG OS_VERSION={default_version}" in package_docker and "opensearchproject/opensearch:${OS_VERSION}" in package_docker
assert "plugins/analysis-dynamic-synonym/" in package_docker, "Package Docker plugin directory mismatch"
assert "!src/**" in (root / ".dockerignore").read_text(), "Docker build must include tests"
assert "!target/package-image/**" in (root / ".dockerignore").read_text(), "Docker build must include packaged plugin"
