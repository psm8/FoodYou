# Our core lives in its own modules next to the original app's code

This app is built on a different idea than Food You, and will not be merged back, but should still take in its updates. New rules therefore go into our own modules and namespace in this repository, and the original's code is used as a library that we change as little as possible. Its packages keep their names.

Stored events of our modules have fixed names of their own instead of class names, so that code can be renamed and moved, for example when the app gets its new name.

## Considered options

- A separate repository: the original is an app and not a published library, so its code would have to be copied and every update merged by hand.
- Renaming the original's packages: every update would conflict, and stored events contain the class names, so existing data would become unreadable.

## Consequences

- The stash and photo logging are ours too, and move to our namespace. The stash was to stay in the original's, because its stored events contained the class names. That reason no longer holds: its events have fixed names, and no stash data had to be kept when they got them, because Kcalibi had not been released.
- Screens stay in the original's app module, in our own package, because they use its theme and navigation.
- Our modules may use the original's code, but it must not use ours, except where screens and dependencies are connected.
