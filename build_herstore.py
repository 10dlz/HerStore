import os, subprocess, zipfile, shutil, hashlib

root = r"C:\Users\Home\Desktop\HerStoreApp"
sdk = r"C:\Users\Home\AppData\Local\Android\Sdk"
bt = os.path.join(sdk, "build-tools", "35.0.0")
android_jar = os.path.join(sdk, "platforms", "android-35", "android.jar")
aapt2 = os.path.join(bt, "aapt2.exe")
d8 = os.path.join(bt, "d8.bat")
zipalign = os.path.join(bt, "zipalign.exe")
apksigner = os.path.join(bt, "apksigner.bat")

build_dir = os.path.join(root, "build_v2")
compiled_res = os.path.join(build_dir, "compiled_res")
classes_dir = os.path.join(build_dir, "classes")
gen_dir = os.path.join(build_dir, "gen")
for d in [build_dir, compiled_res, classes_dir, gen_dir]:
    os.makedirs(d, exist_ok=True)

# 1. Compile resources
res_zips = []
for r, ds, fs in os.walk(os.path.join(root, "res")):
    for f in fs:
        fp = os.path.join(r, f)
        subprocess.run([aapt2, "compile", fp, "-o", compiled_res], check=True)

flat_files = [os.path.join(compiled_res, f) for f in os.listdir(compiled_res) if f.endswith(".flat")]
unaligned_apk = os.path.join(build_dir, "unaligned.apk")
subprocess.run([
    aapt2, "link",
    "-I", android_jar,
    "--manifest", os.path.join(root, "AndroidManifest.xml"),
    "--java", gen_dir,
    "-o", unaligned_apk,
    *flat_files
], check=True)

# 2. Compile Java
java_files = []
for base in [os.path.join(root, "src"), gen_dir]:
    for r, ds, fs in os.walk(base):
        for f in fs:
            if f.endswith(".java"):
                java_files.append(os.path.join(r, f))

subprocess.run([
    "javac", "--release", "11",
    "-classpath", android_jar,
    "-d", classes_dir,
    *java_files
], check=True)

# 3. Convert to DEX
class_files = []
for r, ds, fs in os.walk(classes_dir):
    for f in fs:
        if f.endswith(".class"):
            class_files.append(os.path.join(r, f))

dex_out = os.path.join(build_dir, "dex")
os.makedirs(dex_out, exist_ok=True)
subprocess.run([d8, "--lib", android_jar, "--min-api", "24", "--output", dex_out, *class_files], check=True)

# 4. Pack classes.dex into unaligned.apk
with zipfile.ZipFile(unaligned_apk, "a", compression=zipfile.ZIP_DEFLATED) as zf:
    zf.write(os.path.join(dex_out, "classes.dex"), "classes.dex")

# 5. Zipalign
aligned_apk = os.path.join(build_dir, "aligned.apk")
if os.path.exists(aligned_apk): os.remove(aligned_apk)
subprocess.run([zipalign, "-p", "-f", "4", unaligned_apk, aligned_apk], check=True)

# 6. Sign with debug/release keystore
ks = os.path.join(root, "herstore.jks")
if not os.path.exists(ks):
    subprocess.run([
        "keytool", "-genkeypair", "-v",
        "-keystore", ks,
        "-storepass", "herstore123",
        "-keypass", "herstore123",
        "-alias", "herstore",
        "-keyalg", "RSA", "-keysize", "2048", "-validity", "10000",
        "-dname", "CN=dlz10, O=HerStore, C=RU"
    ], check=True)

final_apk = os.path.join(build_dir, "HerStore.apk")
subprocess.run([
    apksigner, "sign",
    "--ks", ks,
    "--ks-pass", "pass:herstore123",
    "--ks-key-alias", "herstore",
    "--key-pass", "pass:herstore123",
    "--out", final_apk,
    aligned_apk
], check=True)

h = hashlib.sha256()
with open(final_apk, "rb") as f:
    for chunk in iter(lambda: f.read(1024*1024), b""):
        h.update(chunk)
sz_kb = os.path.getsize(final_apk) / 1024
print(f"BUILT: {final_apk} ({sz_kb:.1f} KB) | SHA256={h.hexdigest()}")
