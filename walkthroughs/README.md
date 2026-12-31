# Walkthroughs

Scenes that perform the stories of the app on an emulator and check each result. The same scenes make the videos.

| Command | What it does |
|---|---|
| `scripts/ci-local.sh walkthroughs` | Builds the packaged app, starts the emulator, performs all scenes. Linux with KVM; CI runs it on every pull request |
| `WALKTHROUGH_ARGS=dailyGoal scripts/ci-local.sh walkthroughs` | Only these scenes |
| `WALKTHROUGH_ARGS=--film scripts/ci-local.sh walkthroughs` | Films them too, into `out/clips`. A scene that fails ends it and leaves no video. In CI: run the workflow with "film", which takes about an hour |
| `node walkthroughs/voice.mjs <clips>` | Adds voice and captions to the clips. Windows with ffmpeg |

- `scenes/`: one scene per task: what is said, what is tapped, what must be on the screen. `steps.mjs` has what they share.
- `phone.mjs`: the emulator, driven by Playwright. It refuses to run beside any other device, because a scene deletes the data of the app.
- `photo-server.mjs`: a fake photo server. `scale.png` hangs in front of the emulator's camera.
- `emulator.sh`: creates the emulator and makes it trust the fake server.

A failed scene leaves a screenshot and the log of the phone in `out/`. It is never performed again to make it pass; only a hanging start of the app is.
A new scene has to fail once with the app broken where its sentence makes the claim.
