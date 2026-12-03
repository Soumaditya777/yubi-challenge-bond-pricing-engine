.PHONY: build test run benchmark clean

build:
	./mvnw clean package -DskipTests

test:
	./mvnw test

run:
	./mvnw -q package -DskipTests
	java -jar target/fixed-income-engine-1.0.0.jar --spring.profiles.active=local --spring.main.web-application-type=none --yubi.sample-run=true

benchmark:
	./mvnw test -Dtest=BondPricingBenchmarkRunner

clean:
	./mvnw clean
