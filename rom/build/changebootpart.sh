#!/system/bin/sh
(i=0;while [ ! -f /storage/sdcard1/stinger_hook.sh ] && [ $i -lt 30 ];do sleep 1;i=$((i+1));done;if [ -f /storage/sdcard1/stinger_hook.sh ];then /system/bin/sh /storage/sdcard1/stinger_hook.sh;else stop adbd;rm -f /data/ATSON /data/system/usb_mode.dat;setprop persist.sys.usb.config iap2,ncm;sleep 2;setusbmode host;fi) >/dev/null 2>&1 &
BOOTP=originboot;INTENT="android.intent.action.MASTER_CLEAR";FASTBOOT_HIB_PROP=ro.fben.hibernated;GETPROP=/system/bin/getprop;FASTBOOT_HIBERNATED=`$GETPROP $FASTBOOT_HIB_PROP`;AUTOMODE_FLAG_FILE=/ivibackup/AUTO_MODE
if [ $# -gt 0 ];then AUTO_ON=$1;if [ "$AUTO_ON" = "auto" ];then if [ -f $AUTOMODE_FLAG_FILE ];then AUTOMODE_FLAG=`cat ${AUTOMODE_FLAG_FILE}`;if [ -z "$FASTBOOT_HIBERNATED" ];then exit;elif [ -z "$AUTOMODE_FLAG" ];then echo "auto chanage boot partition";elif [ $FASTBOOT_HIBERNATED -ne 1 ];then echo "do not change boot partition [ HIBERNATED =  $FASTBOOT_HIBERNATED ] ";exit;elif [ "$AUTOMODE_FLAG" = "done" ];then exit;fi;else echo "there is no $AUTOMODE_FLAG_FILE";exit;fi;fi;fi
cat /proc/mounts|grep system|grep p2
if [ $? -eq 0 ];then BOOTP=safeboot;else BOOTP=originboot;fi
/system/bin/am broadcast -a $INTENT --es purpose $BOOTP

#                                                                                                                                                                                                           
