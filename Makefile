# Homebrew does not put Java 17 on the path.
JAVA_HOME ?= $(shell brew --prefix openjdk@17)/libexec/openjdk.jdk/Contents/Home
export JAVA_HOME

.PHONY: demo test verify proof sabotage run office explain record no-other-test-run

# Docker does not tell Testcontainers where it is, and with Colima the socket has another place inside its machine.
WITH_DOCKER = DOCKER_HOST="$${DOCKER_HOST:-$$(docker context inspect --format '{{.Endpoints.docker.Host}}')}" \
	TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock

# One story in the terminal: an invoice, a missing document, a lost answer, and the release of the goods.
demo:
	@$(WITH_DOCKER) ./gradlew --quiet :docket-service:demo

# Every gate that needs no Docker.
test:
	./gradlew ktlintCheck test koverVerify

# The gate of a slice: everything, also the tests with a real PostgreSQL.
verify: no-other-test-run
	$(WITH_DOCKER) ./gradlew ktlintCheck test integrationTest koverVerify

# Many declarations through all faults of the office, and an audit after each round. About 15 seconds for each seed.
# A red run shows its report too, because the findings are in it.
SEEDS = 20
proof: no-other-test-run
	@[ '$(SEEDS)' -ge 3 ] || { echo "SEEDS must be 3 or more. Only every third round stops the service." >&2; exit 1; }
	@rm -f build/proof.md
	@$(WITH_DOCKER) ./gradlew :docket-service:proof -Pproof.seeds='$(SEEDS)' \
		-Pproof.commit="$$(git describe --always --dirty)"; code=$$?; cat build/proof.md; exit $$code

# Takes away one protection after the other, in a copy of the last commit. Each time the proof must turn red.
sabotage: no-other-test-run
	@tools/sabotage.sh

# The service on 127.0.0.1:9090, until Ctrl-C. The README says how to start the database that it needs.
run:
	@./gradlew --quiet :docket-service:bootRun

# The fake customs office on 127.0.0.1:9191, until Ctrl-C. Another seed gives other faults: make office SEED=7
SEED = 1
PORT = 9191
office:
	@./gradlew --quiet :fake-office:office --args='$(SEED) $(PORT)'

# make explain CODE=7612100000 ORIGIN=US VALUE=8000 DOCS=Y053,Y956,Y976
# Reads the saved files only. The day is ON=2026-12-26, or today in UTC, like the day in the files.
TODAY := $(shell date -u +%F)

# A word that make cannot pass on would make the amount wrong, so it stops. VALUE=8 000 comes as VALUE=8 and 000.
# It does not see a name that was typed twice: the last value counts, and the answer shows it.
WORDS = CODE ORIGIN VALUE DOCS ON
GIVEN = $(foreach name,$(.VARIABLES),$(if $(filter command,$(origin $(name))),$(name)))
SPARE = $(strip $(filter-out explain,$(MAKECMDGOALS)) $(filter-out $(WORDS) JAVA_HOME,$(GIVEN)))

# $(value …) is the text as it was typed. Without it make turns $1500 into 500.
DAY = $(if $(filter undefined,$(origin ON)),$(TODAY),$(value ON))
TYPED_WORDS = code=$(value CODE) origin=$(value ORIGIN) value=$(value VALUE) docs=$(value DOCS) on=$(DAY)
explain:
	$(if $(SPARE),$(error '$(SPARE)' is not understood. Write every value without spaces, for $(WORDS)))
	@./gradlew --quiet :docket-service:explain --args='$(TYPED_WORDS)'

# Needs the network. One code at a time: make record CODE=7612100000
record:
	@tools/record-tariff.sh '$(CODE)'

# Two test runs do not fit into the memory of the Mac mini, and a container does not say whether a test uses it. So any
# container stops this, and make verify BESIDE=yes is for containers that only stand by.
no-other-test-run:
	@running="$$(docker ps --format '{{.Names}}')" || { echo "Docker does not answer. Is Colima running?" >&2; exit 1; }; \
	if [ -n "$$running" ] && [ "$(BESIDE)" != yes ]; then \
		echo "These containers are running:" $$running >&2; \
		echo "Wait until no test needs them. If they only stand by, use make verify BESIDE=yes" >&2; exit 1; \
	fi
