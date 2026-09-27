#!/system/bin/sh

APK_FILE=$MODPATH/manager.apk
MANAGER_PKG=org.frknkrc44.hma_oss

install_pkg() {
  pm install --user "$1" "$APK_FILE" 2>&1

  if [ $? -ne 0 ]
  then
    ui_print "! Cannot install the manager app for user $1"
    return 1
  fi

  return 0
}

# collect the users the manager app is already installed for
# (except Xiaomi's dual app space)
INSTALLED_USERS=""

for user in $(pm list users | cut -f1 -d: | cut -f2 -d{ | tail -n +2)
do
  [ "$user" = "999" ] && continue

  if pm path --user "$user" $MANAGER_PKG > /dev/null 2>&1
  then
    INSTALLED_USERS="$INSTALLED_USERS $user"
  fi
done

if [ -n "$INSTALLED_USERS" ]
then
  for user in $INSTALLED_USERS
  do
    ui_print "- Installing manager app update for user $user"

    install_pkg "$user"
  done
else
  ui_print "- Installing manager app for user 0"

  install_pkg 0
fi
