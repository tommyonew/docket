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
# Reads the saved files only. The day is today, or ON=2026-12-26.
ON ?= $(shell date +%F)
# The shell gives VALUE=8 000 to make as VALUE=8 and a second target, and an amount for 8 pounds would be wrong.
SPARE = $(filter-out explain,$(MAKECMDGOALS))
explain:
	$(if $(SPARE),$(error '$(SPARE)' is not understood. Write every value without spaces))
	@./gradlew --quiet :docket-service:explain \
		--args='code=$(CODE) origin=$(ORIGIN) value=$(VALUE) docs=$(DOCS) on=$(ON)'

# Needs the network. One code at a time: make record CODE=7612100000
record:
	@tools/record-tariff.sh '$(CODE)'

# Two test runs do not fit into the memory of the Mac mini.
no-other-test-run:
	@if [ -n "$$(docker ps --quiet --filter label=org.testcontainers=true 2>/dev/null)" ]; then \
		echo "Another test run has containers open. Start make verify again when it is done." >&2; exit 1; \
	fi
