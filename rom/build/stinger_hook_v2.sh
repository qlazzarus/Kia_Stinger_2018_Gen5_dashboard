#!/system/bin/sh
# Stinger SD hook v2: ADB switch + dashboard.apk auto install/update/launch
SD=/storage/sdcard1
# Copy the dashboard's logs to the card (only while LOG_COPY is on it).
if [ -f $SD/stinger_log.sh ]; then /system/bin/sh $SD/stinger_log.sh & fi
FLAG=$SD/ADB_ON
APK=$SD/dashboard.apk
PKG=com.stinger.dashboard
ACT=com.stinger.dashboard/.MainActivity
STATE=/data/local/stinger
LOG=$STATE/hook.log
BB=/system/bin/busybox

mkdir $STATE 2>/dev/null
chmod 755 $STATE 2>/dev/null
touch $LOG 2>/dev/null
chmod 644 $LOG 2>/dev/null
log() { echo "[hook] $*" >> $LOG; }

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

# v3.4.2: 첫 번째 ensure_host는 setusbmode host를 반드시 실행해 USB 호스트 포트의
# 전원/역할을 실제로 켠다. boot 직후 프로퍼티만 usb_host/iap2,ncm로 보여도 setusbmode host를
# 생략하면 USB 장치가 하나도 인식되지 않았다(13:51/14:00/14:03 부팅 obd usb list none).
# 두 번째(8초 뒤) 확인만 이미 정상이면 다시 전환하지 않는다(12:30:21 재전환 때 CarPlay 끊김).
host_ok() {
    [ "$(getprop sys.usb.mode)" = "usb_host" ] &&
    [ "$(getprop persist.sys.usb.config)" = "iap2,ncm" ] &&
    [ "$(getprop init.svc.adbd)" != "running" ] &&
    [ ! -e /data/ATSON ] && [ ! -e /data/system/usb_mode.dat ]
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

ensure_host_if_needed() {
    if host_ok; then
        log "host already ok mode=$(getprop sys.usb.mode) cfg=$(getprop persist.sys.usb.config) adbd=$(getprop init.svc.adbd)"
        return 0
    fi
    ensure_host
}


# This unit has no working USB permission dialog (UsbService starts com.android.systemui,
# but this unit runs com.android.ivisystemui). A root helper grants USB OBD permission to the app.
usb_grant_loop() {
    last=
    while true; do
        UID=$(/system/bin/busybox stat -c %u /data/data/com.stinger.dashboard 2>/dev/null)
        APK=$(/system/bin/pm path com.stinger.dashboard 2>/dev/null | /system/bin/busybox awk -F: 'NR==1{print $2}')
        if [ -n "$UID" ] && [ -n "$APK" ] && [ -f "$APK" ]; then
            cur="$UID|$APK"
            if [ "$cur" != "$last" ]; then
                log "usb_grant: start uid=$UID apk=$APK"
                last="$cur"
            fi
            CLASSPATH="$APK" ANDROID_ROOT=/system ANDROID_DATA=/data /system/bin/app_process /system/bin com.stinger.dashboard.UsbGrant "$UID" >> $STATE/usb_grant.log 2>&1
            log "usb_grant: helper exited rc=$? uid=$UID apk=$APK"
            last=
        else
            if [ "$last" != missing ]; then
                log "usb_grant: waiting uid='$UID' apk='$APK'"
                last=missing
            fi
        fi
        sleep 15
    done
}

app_install_launch() {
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

if [ -f "$FLAG" ]; then
    log "start flag=on mode=$(getprop sys.usb.mode) cfg=$(getprop persist.sys.usb.config)"
else
    log "start flag=off mode=$(getprop sys.usb.mode) cfg=$(getprop persist.sys.usb.config)"
fi

# App install/launch is independent of the ADB flag; run concurrently with USB switch.
app_install_launch &
usb_grant_loop &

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
    ensure_host_if_needed
    log "done host"
fi
