SKIPMOUNT=true
ui_print 'vivo 应用 144Hz：安装完成后从 KSU 打开 WebUI 选择应用。'
ui_print '无需重启即可手动应用；不修改系统分区。'
set_perm "$MODPATH/refreshctl.sh" 0 0 0755
set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/boot-completed.sh" 0 0 0755
set_perm "$MODPATH/action.sh" 0 0 0755
set_perm "$MODPATH/uninstall.sh" 0 0 0755
