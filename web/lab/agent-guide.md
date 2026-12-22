# Syncora Video Lab — tester guide

Open the lab page in Syncora's browser on web or Android. The page is public and uses locally generated test clips. No account is needed to run the page checks.

## Web

1. Open the lab URL in the Syncora browser.
2. Open Video explorer. On the same origin, expect two distinct MP4 entries.
3. Play Test A and Test B. Select Watch together only if you intend to create a room.
4. Use Add delayed video, then reopen the explorer. The duplicate source should not add a third distinct entry.
5. Open Empty page and check the empty state.

## Android

1. Open the same lab URL in the Syncora in-app browser.
2. Play each test clip, open Video explorer, and record the entries shown.
3. Try the direct MP4 and HLS playlist links separately. Record whether playback and room selection work.
4. Check the empty page. Record the device/app version and any visible error manually.

## Report

The Run checks button tests only the page's own media list and playback. Copy the report and add your platform, scenario, observed result, and expected result. Do not include account details, room codes, or private URLs.

The lab cannot verify a third-party site's playback or an Android device from a web page. Browser embedding and supported media formats vary by platform.
