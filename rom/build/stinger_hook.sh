#!/system/bin/sh
# Stinger SD hook v1 (ADB switch only; no APK install yet)
SD=/storage/sdcard1
FLAG=$SD/ADB_ON
STATE=/data/local/stinger
LOG=$STATE/hook.log
mkdir $STATE 2>/dev/null
log() { echo "[hook] $*" >> $LOG; }

if [ -f "$FLAG" ]; then
    log "start flag=on mode=$(getprop sys.usb.mode) cfg=$(getprop persist.sys.usb.config)"
else
    log "start flag=off mode=$(getprop sys.usb.mode) cfg=$(getprop persist.sys.usb.config)"
fi

ensure_device() {
    touch /data/ATSON
    echo usb_device > /data/system/usb_mode.dat
    sync
    setprop persist.sys.usb.config mtp,adb
    sleep 2
    setusbmode device
    sleep 1
    log "device pass mode=$(getprop sys.usb.mode) cfg=$(getprop persist.sys.usb.config) adbd=$(getprop init.svc.adbd)"
}

ensure_host() {
    stop adbd
    rm -f /data/ATSON /data/system/usb_mode.dat
    setprop persist.sys.usb.config iap2,ncm
    sleep 2
    setusbmode host
    sleep 1
    log "host pass mode=$(getprop sys.usb.mode) cfg=$(getprop persist.sys.usb.config) adbd=$(getprop init.svc.adbd)"
}

if [ -f "$FLAG" ]; then
    log "ADB_ON present -> usb_device ADB"
    ensure_device
    sleep 8
    ensure_device
    log "done device"
else
    log "ADB_ON absent -> stock host/CarPlay"
    ensure_host
    sleep 8
    ensure_host
    log "done host"
fi
