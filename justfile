# SDLC pipeline shortcuts. The orchestrator reads BOT_GH_TOKEN (the bot's GitHub token) from the environment.

sdlc := justfile_directory() / ".sdlc/orchestrator/target/sdlc-runner"

# Every issue and PR in the pipeline, by state
status:
    {{sdlc}} status

# What would run next, and why; runs nothing
next:
    {{sdlc}} next

# Run one stage for one issue or PR, e.g. `just run 3 implement`
run number stage:
    {{sdlc}} run {{number}} {{stage}}

# Run what `next` picks until only items waiting on a human or CI are left, then report.
# `just loop --parallel 3` runs up to three stages at once, each on a different item.
# With SDLC_NTFY_TOPIC set, the report is also pushed to ntfy.sh/<topic> (the ntfy phone app).
loop *args:
    mkdir -p ~/.sdlc && {{sdlc}} loop {{args}} 2>&1 | tee ~/.sdlc/last-loop.txt
    if [ -n "${SDLC_NTFY_TOPIC:-}" ]; then curl -fsS -o /dev/null -H "Title: SDLC loop done" --data-binary @"$HOME/.sdlc/last-loop.txt" "https://ntfy.sh/$SDLC_NTFY_TOPIC"; fi

# Build the orchestrator as a native binary (needs GRAALVM_HOME pointing to Mandrel or GraalVM for Java 25)
build:
    cd .sdlc/orchestrator && mvn -B package -Dnative
