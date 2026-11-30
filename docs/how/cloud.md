# OEM cloud services

OEM applications that work with the cloud of the vehicle maker are prepared, started and observed like every other OEM application: they run unchanged and show their own offline, no-account or connection screens. Voyemu imitates no server of a vehicle maker and supplies no account.

## Network of the guest

The Android emulator gives the multimedia a Wi-Fi network and a mobile data network with their usual addresses. Without `--network=yes` of [`start`](launch.md#launch-options), both reach neither the host nor the internet, so the OEM applications see the same offline network on every host. `--network=yes` adds the outbound NAT of the host: OEM applications then reach the servers of the vehicle maker with the identity of the emulated vehicle, and what they show depends on those servers.

## Telematics unit

The telematics unit (TBox) is a separate unit of the vehicle with its own firmware: it gives the vehicle its mobile network and carries emergency and service calls, remote control and the transfer of its logs. It is not a cloud service, and Voyemu does not emulate it yet. On the Free profiles the OEM applications look for its service `dls_tbox_service` five times a second until it appears; a Voyemu stand-in registers that service only to stop the lookups. The stand-in reports no TBox connection, no mobile network and empty identity values such as VIN, IMEI and ICCID, and ignores calls, updates and log transfers.

## Applications

The table lists the installed OEM applications whose function depends on the cloud of the vehicle maker or of a service partner and what is unavailable without it.

| Application | Profiles | Unavailable without the cloud |
| --- | --- | --- |
| Account Center `com.qinggan.app.login` | Free 6.0.3, NXP RC45, 6.11.1, 7.3.1 | Sign-in to the vehicle account and everything bound to a signed-in account |
| Qing AI voice assistant `com.qinggan.ivoka` | Free 6.0.3, NXP RC45, 6.11.1, 7.3.1 | Online speech recognition and answers, the online audio content of Ximalaya |
| Funn Audio `com.tencent.wecarflow` | Free 6.0.3, 6.11.1, 7.3.1 | Tencent online music and audio and the Tencent account |
| Bill `com.pateo.flutter_order_center` | Free 6.0.3, NXP RC45, 6.11.1, 7.3.1 | Orders and payments |
| Cloud Space `com.reachauto.clouddesk` | Free 6.0.3, 7.3.1 | Cloud storage |
| FREE encyclopedia `com.iflytek.autofly.motormaster` | Free 6.0.3, NXP RC45 | Online answers about the vehicle |
| Message center, voice clone, user setting tracking, analytics | Free 6.0.3 | Cloud messages, cloud voice cloning and synthesis, the upload of settings and usage data |
| Navigation `com.pateonavi.naviapp` | Free 6.0.3, NXP RC45 | Online search, routing and traffic |
| Baidu Maps `com.baidu.naviauto` | Free 7.3.1 | Online maps, search and routing |
| Music `com.qinggan.app.music` | Free 6.0.3, 6.11.1, 7.3.1, RC1 | Kuwo online music, which these profiles keep off, and on Free 6.11.1 and 7.3.1 the CloudListen online radio, which preparation removes; the USB drive and Bluetooth sources remain |
| HUAWEI HiCar `com.huawei.hicar` | Free 6.0.3, NXP RC45, 6.11.1, 7.3.1 | Projection of a Huawei phone, which needs a real phone |

The OEM `SystemPolicy` of the Free profiles checks the internet by pinging public DNS servers every few seconds and reports the network offline to the other OEM applications. The Passion applications of the vehicle maker have not been checked yet.
