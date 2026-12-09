# fal-video

Generates a video from a text prompt with fal's queue API and saves it to `videos/`.
There is a window to click through and a command-line script. Both use the same code.

## The app

```bash
./app
```

1. Paste your fal API key. Tick "Remember in my Keychain" to have it filled in next time.
2. Describe the video.
3. Change any setting you like: model, length, resolution, shape, prompt rewriting, seed.
   "Other settings" takes any further input the model accepts, one `name=value` per line.
   An empty box leaves that setting out of the request.
4. Click "Generate video". The status line shows the queue position and a running clock.

When it finishes, the video is saved to `Movies/fal-video` in your home folder and opens in
your video player. The fal link is shown too, with
"Play video" and "Show in Finder" buttons.

The key is stored in your login keychain as an item named `fal-video`, through macOS's
`security` tool. "Forget" deletes it. You can see it in the Keychain Access app.

The terminal prints a few Java warnings about "restricted methods" when the app starts.
They come from JavaFX on a new Java and can be ignored.

### As a double-clickable Mac app

```bash
./package-app
```

This builds `dist/fal video maker.app` with Java's `jpackage` tool. It carries its own copy of
Java, so it is about 155 MB and runs without the terminal. Drag it into Applications if you
like. Run the script again after changing the code.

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
and downloads the finished video into `videos/`.

## Script settings

Any input the model accepts can be set with `--set=name=value`:

```bash
./generate "a red fox running through snow" --set=duration=5 --set=aspect_ratio=9:16
```

The default model is `minimax/h3-max-turbo/text-to-video`. Its defaults here are a 5 second,
768P, 16:9 video with `prompt_expansion_mode=balanced`. On 9 Dec 2026 fal's pricing page listed
it at $0.025 per second, so about 13 cents for 5 seconds. Check the model's page before a long
or 1080P video.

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
3. `GET response_url` for the result, then download `video.url`.

The status and result addresses always come from fal's reply. Building them from the model id
fails for ids with a sub-path: fal answers 405.

## Tests

```bash
mvn test
```

The tests run against a fake fal server on localhost, so they cost nothing and need no key.
