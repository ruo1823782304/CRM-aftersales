"""Run isolated Java permission checks; never package, restart, or write target/ or dist/."""
from pathlib import Path
import os
import subprocess
import sys
from zipfile import ZipFile

root = Path(__file__).resolve().parents[1]
backend = root / "RuoYi-Vue-master"
subprocess.run([sys.executable, str(root / "scripts/check_java_module_boundaries.py")], check=True, cwd=root)
output = root / "tmp/named-permission-check"
libraries = output / "lib"
libraries.mkdir(parents=True, exist_ok=True)
with ZipFile(backend / "ruoyi-admin/target/ruoyi-admin.jar") as archive:
    for name in archive.namelist():
        if name.startswith("BOOT-INF/lib/") and name.endswith(".jar"):
            destination = libraries / Path(name).name
            if not destination.exists():
                destination.write_bytes(archive.read(name))

modules = [backend / module for module in ("ruoyi-common", "ruoyi-system", "ruoyi-framework", "ruoyi-admin")]
classpath = os.pathsep.join(str(path) for path in [
    output / "classes", *libraries.glob("*.jar"), *(module / "target/classes" for module in modules)
])
sourcepath = os.pathsep.join(str(module / "src/main/java") for module in modules)
system = backend / "ruoyi-system/src/main/java/com/ruoyi/system"
sources = [system / "utils" / (name + ".java") for name in (
    "CrmNamedDataExemption", "CrmDataScopeUtils", "CrmBusinessLeadPermissionUtils", "CrmBusinessPromotionPermissionUtils"
)]
sources += [system / "service/impl" / ("Crm" + name + "ServiceImpl.java") for name in (
    "Forecast", "Completed", "ProjectForecast", "WeeklyReport", "BidInfo", "Customer", "Issue",
    "Contract", "Invoice", "Payment", "Patch", "InvoiceAnomaly", "PaymentAnomaly", "BusinessLead"
)]
sources += list((backend / "ruoyi-admin/src/main/java/com/ruoyi/controller").glob("Crm*Controller.java"))
available = ["CrmNamedPersonnelScopeTest", "CrmNamedDataExemptionTest", "CrmRecordCreatePermissionTest"]
tests = sys.argv[1:] or available[:2]
if not set(tests).issubset(available):
    raise SystemExit("Unknown permission check")
sources += [backend / ("ruoyi-admin" if name == "CrmRecordCreatePermissionTest" else "ruoyi-system")
            / "src/test/java/com/ruoyi/system/utils" / (name + ".java") for name in tests]
arguments = ["-encoding", "UTF-8", "-proc:none", "-d", str(output / "classes"),
             "-cp", classpath, "-sourcepath", sourcepath, *map(str, sources)]
argument_file = output / "javac.args"
argument_file.write_text("\n".join('"' + value.replace("\\", "/") + '"' for value in arguments), encoding="utf-8")
subprocess.run(["javac", "@" + str(argument_file)], check=True, cwd=root)
for test in tests:
    subprocess.run(["java", "-cp", classpath, "com.ruoyi.system.utils." + test], check=True, cwd=root)
