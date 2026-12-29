#!/system/bin/sh
# Stinger SD hook (final, 2026-12-29; APK v3.4 versionCode 25)
# - ADB_ON device-mode feature and test/root-probe code were removed.
# - Normal boot never switches USB when it is already stock host/CarPlay.
#   Only leftover device-mode state from the old ADB_ON tests is cleared once.
# - Starts stinger_log.sh and installs/launches dashboard.apk. The USB OBD
#   permission helper is intentionally not started (Bluetooth OBD is unaffected).
SD=/storage/sdcard1
STATE=/data/local/stinger
LOG=$STATE/hook.log
BB=/system/bin/busybox
mkdir $STATE 2>/dev/null
chmod 755 $STATE 2>/dev/null
touch $LOG 2>/dev/null
chmod 644 $LOG 2>/dev/null
log() { echo "[hook] $*" >> $LOG; }

log "start mode=$(getprop sys.usb.mode) cfg=$(getprop persist.sys.usb.config) adbd=$(getprop init.svc.adbd)"

# Remove temporary ADB diagnostic files left in /data/local/tmp (best effort).
rm -rf /data/local/tmp/probe /data/local/tmp/root_probe.txt /data/local/tmp/root_probe2.txt /data/local/tmp/root_probe3.txt /data/local/tmp/ask.dex /data/local/tmp/ask.zip /data/local/tmp/sendraw.zip /data/local/tmp/hello.dex /data/local/tmp/classes.dex /data/local/tmp/mico_ver.bin /data/local/tmp/mico_code_head.bin 2>/dev/null

# One-time cleanup of old ADB_ON device-mode state (ADB_ON is no longer supported).
if [ -e /data/ATSON ] || [ -e /data/system/usb_mode.dat ] || [ "$(getprop sys.usb.mode)" != "usb_host" ] || [ "$(getprop persist.sys.usb.config)" != "iap2,ncm" ] || [ "$(getprop init.svc.adbd)" = "running" ]; then
    stop adbd
    rm -f /data/ATSON /data/system/usb_mode.dat
    setprop persist.sys.usb.config iap2,ncm
    sleep 2
    setusbmode host
    sleep 1
    log "host restore mode=$(getprop sys.usb.mode) cfg=$(getprop persist.sys.usb.config) adbd=$(getprop init.svc.adbd)"
else
    log "host already ok mode=$(getprop sys.usb.mode) cfg=$(getprop persist.sys.usb.config) adbd=$(getprop init.svc.adbd)"
fi

if [ -f "$SD/stinger_log.sh" ]; then /system/bin/sh $SD/stinger_log.sh & fi

app_install_launch() {
    APK=$SD/dashboard.apk
    PKG=com.stinger.dashboard
    ACT=com.stinger.dashboard/.MainActivity
    if [ ! -f "$APK" ]; then
        log "app: no $APK"
        return
    fi
    MD5=$($BB md5sum "$APK" 2>/dev/null | $BB awk '{print $1}')
    if [ -z "$MD5" ]; then
        log "app: md5 failed for $APK"
        return
    fi
    OLD=$(cat $STATE/dashboard.md5 2>/dev/null)
    INST=$(pm path $PKG 2>/dev/null)
    if [ -z "$INST" ] || [ "$MD5" != "$OLD" ]; then
        log "app: install needed installed='$INST' old='$OLD' new='$MD5'"
        OUT=$(pm install -r "$APK" 2>&1)
        log "pm install: $OUT"
        INST2=$(pm path $PKG 2>/dev/null)
        case "$OUT" in
            *Success*)
                if [ -n "$INST2" ]; then
                    echo "$MD5" > $STATE/dashboard.md5
                    log "app: installed $INST2 md5=$MD5"
                else
                    log "app: install reported Success but package path empty"
                fi
                ;;
            *)
                log "app: install failed (old package kept: '$INST2')"
                ;;
        esac
    else
        log "app: up to date md5=$MD5"
    fi
    sleep 3
    i=0
    while [ $i -lt 4 ]; do
        OUT=$(am start -n $ACT 2>&1)
        log "am start try $i: $OUT"
        sleep 3
        if $BB ps | $BB grep -q "$PKG"; then
            log "app: running"
            break
        fi
        i=$((i+1))
    done
}

app_install_launch &
