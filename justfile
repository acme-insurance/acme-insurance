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

# Run what `next` picks until only items waiting on a human or CI are left, then report
loop:
    {{sdlc}} loop

# Build the orchestrator as a native binary (needs GRAALVM_HOME pointing to Mandrel or GraalVM for Java 25)
build:
    cd .sdlc/orchestrator && mvn -B package -Dnative
