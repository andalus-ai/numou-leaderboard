package tech.kayys.numou.leaderboard.architecture;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
class LeaderboardDomainArchitectureTest {
 @Test void domainDoesNotDependOnInfrastructureOrConsumers(){
  noClasses().that().resideInAPackage("tech.kayys.numou.leaderboard.domain..").should().dependOnClassesThat().resideInAnyPackage(
   "jakarta..","javax..","io.quarkus..","org.hibernate..","org.springframework..","io.smallrye..","org.apache.kafka..","com.fasterxml.jackson..",
   "tech.kayys.numou.identity..","tech.kayys.numou.workforce..","tech.kayys.numou.mobility..","tech.kayys.numou.commerce..","tech.kayys.numou.finance..")
   .check(new ClassFileImporter().importPackages("tech.kayys.numou.leaderboard.domain"));
 }
}
