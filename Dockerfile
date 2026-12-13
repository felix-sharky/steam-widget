FROM maven:3.10.2-eclipse-temurin-25-alpine AS build
WORKDIR /app

COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -q clean package -DskipTests

FROM eclipse-temurin:25-jre-alpine
WORKDIR /app

# Fonts for non-Latin names (CJK, Thai, Arabic, Devanagari); Java's Dialog fallback uses them via fontconfig
RUN apk add --no-cache fontconfig freetype font-noto-cjk font-noto-thai font-noto-arabic font-noto-devanagari \
    && fc-cache -f

COPY --from=build /app/target/*.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
