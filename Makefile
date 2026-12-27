# Homebrew does not put Java 17 on the path.
JAVA_HOME ?= $(shell brew --prefix openjdk@17)/libexec/openjdk.jdk/Contents/Home
export JAVA_HOME

.PHONY: test verify explain record no-other-test-run

# Every gate that needs no Docker.
test:
	./gradlew ktlintCheck test koverVerify

# The gate of a slice. S06 adds the integration tests.
verify: no-other-test-run test

# make explain CODE=7612100000 ORIGIN=US VALUE=8000 DOCS=Y053,Y956,Y976
# Reads the saved files only. The day is ON=2026-12-26, or today in UTC, like the day in the files.
TODAY := $(shell date -u +%F)

# A word that make cannot pass on would make the amount wrong, so it stops: VALUE=8 000 comes as VALUE=8 and a target 000.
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

# Two test runs do not fit into the memory of the Mac mini.
no-other-test-run:
	@if [ -n "$$(docker ps --quiet --filter label=org.testcontainers=true 2>/dev/null)" ]; then \
		echo "Another test run has containers open. Start make verify again when it is done." >&2; exit 1; \
	fi
