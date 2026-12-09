# fal-video

Generates a video, an image or spoken audio from text with fal's queue API.
There is a window to click through and a command-line script. Both use the same code.

## The app

```bash
./app
```

1. Paste your fal API key. Tick "Remember in my Keychain" to have it filled in next time.
2. Choose what to make: Video, Image or Speech.
3. Describe it, or for speech, type the words to say.
4. Change any setting you like. Each kind has its own boxes, for example length and shape for
   video, size for an image, voice and speed for speech. "Other settings" takes any further
   input the model accepts, one `name=value` per line. An empty box leaves that setting out.
5. Click Generate. The status line shows the queue position and a running clock.

When it finishes, the file opens in its usual app. The fal link is shown too, with "Open it"
and "Show in Finder" buttons. Files are saved in your home folder:

| Kind | Saved in | Default model |
|---|---|---|
| Video | `Movies/fal-video` | `minimax/h3-max-turbo/text-to-video` |
| Image | `Pictures/fal-video` | `fal-ai/flux/schnell` |
| Speech | `Music/fal-video` | `fal-ai/kokoro/american-english` |

The key is stored in your login keychain as an item named `fal-video`, through macOS's
`security` tool. "Forget" deletes it. You can see it in the Keychain Access app.

The terminal prints a few Java warnings when the app starts. They come from JavaFX on a new
Java and can be ignored.

### As a double-clickable Mac app

```bash
./package-app
```

This builds `dist/fal media maker.app` with Java's `jpackage` tool. It carries its own copy of
Java, so it is about 155 MB and runs without the terminal. Drag it into Applications if you
like. Run the script again after changing the code.

### What it costs

Prices as listed on each model's fal page on 9 Dec 2026. Check the page before a big job.

- Video: billed per second, by resolution. $0.025 at 480P, $0.04 at 768P, $0.08 at 1080P.
  The default 5 seconds at 768P is about 20 cents. Length can be 1 to 15 seconds.
- Image: $0.003 per megapixel, so well under a cent each.
- Speech: $0.02 per 1000 characters.

## The script

Set your key once per terminal window (never put it in a file here):

```bash
export FAL_KEY="your-key-here"
```

Then:

```bash
./generate "a red fox running through snow"
```

The script compiles the project, submits the request, prints the queue status while it waits,
and downloads the finished file into `output/`.

## Script settings

The script makes a video unless told otherwise:

```bash
./generate --type=image "a red fox in the snow" --set=image_size=square_hd
```

```bash
./generate --type=speech "Hello from fal" --set=voice=am_adam
```

Any input the model accepts can be set with `--set=name=value`:

```bash
./generate "a red fox running through snow" --set=duration=8 --set=aspect_ratio=9:16
```

Use another model with `FAL_MODEL`. No defaults are sent for other models, so add what the
model's API page asks for with `--set`:

```bash
FAL_MODEL=fal-ai/pixverse/v6/text-to-video ./generate "a red fox running through snow"
```

## How it talks to fal

1. `POST https://queue.fal.run/<model-id>` with `Authorization: Key $FAL_KEY` and the input as JSON.
   The reply holds `request_id`, `status_url` and `response_url`.
2. `GET status_url` every 3 seconds until `status` is `COMPLETED`
   (`IN_QUEUE` and `IN_PROGRESS` come first).
3. `GET response_url` for the result, then download the file it links to
   (`video.url`, `images[0].url` or `audio.url`).

The status and result addresses always come from fal's reply. Building them from the model id
fails for ids with a sub-path: fal answers 405.

## Tests

```bash
mvn test
```

The tests run against a fake fal server on localhost, so they cost nothing and need no key.
