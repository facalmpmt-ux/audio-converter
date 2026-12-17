p = 'android/app/src/main/AndroidManifest.xml'
s = open(p, encoding='utf-8').read()
perms = ''.join('    <uses-permission android:name="android.permission.%s" />\n' % n for n in
    ['FOREGROUND_SERVICE', 'FOREGROUND_SERVICE_DATA_SYNC', 'WAKE_LOCK', 'POST_NOTIFICATIONS',
     'REQUEST_IGNORE_BATTERY_OPTIMIZATIONS'])
assert '<application' in s and '</application>' in s
s = s.replace('<application', perms + '    <application', 1)
s = s.replace('</application>', '    <service android:name=".ConvertService" android:exported="false" android:foregroundServiceType="dataSync" />\n    </application>', 1)
open(p, 'w', encoding='utf-8').write(s)
print('manifest patched')
