#!/system/bin/sh

MODDIR="${0%/*}"
PKG=org.frknkrc44.hma_oss
ACTIVITY=org.frknkrc44.hma_oss.ui.activity.MainActivity
APK_FILE="$MODDIR/manager.apk"

# reload module status first (regardless of launch outcome)
sh "$MODDIR/update_desc.sh"
echo "- Updated module status"

install_pkg() {
  pm install --user "$1" "$APK_FILE" 2>&1

  if [ $? -ne 0 ]
  then
    echo "! Cannot install the manager app for user $1"
    return 1
  fi

  return 0
}

launch_pkg() {
  echo "- Launching HMA-OSS manager on user $1"
  am start -n $PKG/$ACTIVITY --user "$1"
}

has_pkg() {
  # except Xiaomi's dual app space
  [ "$1" = "999" ] && return 1

  pm path --user "$1" $PKG > /dev/null 2>&1
}

# prefer the user in front of the screen
CURRENT_USER=$(am get-current-user 2>/dev/null)

if [ -n "$CURRENT_USER" ] && has_pkg "$CURRENT_USER"
then
  launch_pkg "$CURRENT_USER"
  exit 0
fi

for user in $(pm list users | cut -f1 -d: | cut -f2 -d{ | tail -n +2)
do
  if has_pkg "$user"
  then
    launch_pkg "$user"
    exit 0
  fi
done

echo "- Manager app not found, installing for user 0"

if install_pkg 0
then
  launch_pkg 0
fi
