package in.dishdash.common.testing;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideOutsideOfPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;

import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.repository.Repository;

/** What every service keeps to. Each has an ArchitectureTest that points these at its own package. */
public interface ArchitectureRules {
    @ArchTest
    ArchRule webIsTheOutermostLayer = noClasses()
            .that()
            .resideOutsideOfPackage("..web..")
            .should()
            .dependOnClassesThat(resideInAPackage("in.dishdash.(*).web..").and(resideOutsideOfPackage("in.dishdash.common..")))
            .allowEmptyShould(true);

    @ArchTest
    ArchRule controllersGoThroughAService = noClasses()
            .that()
            .resideInAPackage("..web..")
            .should()
            .dependOnClassesThat()
            .areAssignableTo(Repository.class)
            .allowEmptyShould(true);

    /** An event must be stored in the same transaction as the change it tells of, or one can exist without the other. */
    @ArchTest
    ArchRule eventsGoThroughTheOutbox = noClasses()
            .should()
            .dependOnClassesThat()
            .haveFullyQualifiedName("org.springframework.cloud.stream.function.StreamBridge")
            .orShould()
            .dependOnClassesThat()
            .haveFullyQualifiedName("org.springframework.kafka.core.KafkaTemplate");

    @ArchTest
    ArchRule dependenciesComeThroughTheConstructor =
            noFields().should().beAnnotatedWith(Autowired.class).allowEmptyShould(true);

    /** Tests can move a Clock; they cannot move Instant.now(). */
    @ArchTest
    ArchRule timeComesFromTheClock = noClasses().should().callMethod(Instant.class, "now");
}
