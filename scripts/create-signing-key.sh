#!/usr/bin/env bash
# Makes the key that signs the app. Run it once, in a terminal, and back up the folder it creates.
# The password is typed here and nowhere else, and nothing is uploaded.
set -euo pipefail

folder="${RAD_KEY_FOLDER:-$HOME/.rad-music-player}"
java_home="${JAVA_HOME:-$HOME/Applications/android-studio/jbr}"

if [ -e "$folder/release.jks" ]; then
    echo "A key already exists in $folder. Nothing was changed."
    exit 1
fi

read -rsp "Choose a password (at least 6 letters or numbers): " password; echo
read -rsp "Type it again: " again; echo
if [ "$password" != "$again" ]; then echo "The passwords differ. Please run this again."; exit 1; fi
if ! [[ "$password" =~ ^[A-Za-z0-9]{6,}$ ]]; then
    echo "Please use only letters and numbers, and at least 6 of them."; exit 1
fi

umask 077 # Only your account may read the files.
mkdir -p "$folder"
# Passed through the environment, because other programs can see a command's arguments.
RAD_PASSWORD="$password" "$java_home/bin/keytool" -genkeypair -keystore "$folder/release.jks" \
    -alias rad -keyalg RSA -keysize 4096 -validity 20000 -dname "CN=Rad Music Player" \
    -storepass:env RAD_PASSWORD -keypass:env RAD_PASSWORD
printf 'password=%s\n' "$password" > "$folder/keystore.properties"

echo "Done. Now copy the folder $folder to a safe place, such as a USB stick."
echo "Without it, future versions cannot update the app on your phone."
