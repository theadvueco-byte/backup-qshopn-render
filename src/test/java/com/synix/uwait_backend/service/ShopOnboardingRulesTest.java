package com.synix.uwait_backend.service;

import com.synix.uwait_backend.model.Shop;
import com.synix.uwait_backend.model.ShopStatus;
import com.synix.uwait_backend.model.User;
import com.synix.uwait_backend.repository.*;
import com.synix.uwait_backend.util.PaymentImageValidator;
import com.synix.uwait_backend.util.ShopInputRules;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Onboarding sheet: ONB-* (address, location, UPI proof, order of the steps, shop link). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ShopOnboardingRulesTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};

    @Mock private AdminNotificationService adminNotificationService;
    @Mock private AdminRepository adminRepo;
    @Mock private ShopRepository shopRepository;
    @Mock private UserRepository userRepository;
    @Mock private SubscriptionService subscriptionService;
    @Mock private FileStorageService fileStorageService;
    @Mock private PaymentImageValidator paymentImageValidator;
    @Mock private PaymentProofAuditRepository paymentProofAuditRepository;
    @Mock private EmailNotificationService emailNotificationService;
    @Mock private PlatformSettingRepository platformSettingRepository;
    @InjectMocks private ShopOnboardingServiceImpl service;

    private User owner;
    private Shop shop;

    private static byte[] png(int size) {
        byte[] d = new byte[size];
        System.arraycopy(PNG, 0, d, 0, PNG.length);
        return d;
    }

    private static Shop complete(Shop s) {
        s.setShopName("Demo Shop");
        s.setCategory("Grocery");
        s.setWhatsappNumber("9876543210");
        s.setFullAddress("12 Main Road");
        s.setCity("Chennai");
        s.setPincode("600001");
        s.setLogoPath("logos/a.png");
        return s;
    }

    private static Shop addr(String address, String area, String city, String pin, String upi) {
        Shop s = new Shop();
        s.setFullAddress(address);
        s.setArea(area);
        s.setCity(city);
        s.setPincode(pin);
        s.setUpiId(upi);
        return s;
    }

    private String message(Runnable r) {
        return assertThrows(RuntimeException.class, r::run).getMessage();
    }

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "verifyUpiId", "platform@bank");
        ReflectionTestUtils.setField(service, "verifyUpiName", "qshopn");
        ReflectionTestUtils.setField(service, "platformSettingRepository", platformSettingRepository);
        owner = new User();
        owner.setEmail("owner@example.com");
        shop = new Shop();
        shop.setOwner(owner);
        shop.setOwnerEmail("owner@example.com");
        shop.setStatus(ShopStatus.DRAFT);
        shop.setPublicCode("ABC123");
        when(userRepository.findByEmail("owner@example.com")).thenReturn(Optional.of(owner));
        when(shopRepository.findByOwner(owner)).thenReturn(Optional.of(shop));
        when(shopRepository.save(any(Shop.class))).thenAnswer(i -> i.getArgument(0));
    }

    // ----- the plain rules -----

    @Test
    void addressRules() {
        assertEquals("12 Main Road", ShopInputRules.fullAddress("  12   Main Road "));
        for (String bad : new String[]{null, "", "   ", "abc", "<b>x</b> street", "x".repeat(251)}) {
            assertThrows(IllegalArgumentException.class, () -> ShopInputRules.fullAddress(bad), String.valueOf(bad));
        }
        assertEquals("x".repeat(250), ShopInputRules.fullAddress("x".repeat(250)));
        assertNull(ShopInputRules.area("  "));
        assertThrows(IllegalArgumentException.class, () -> ShopInputRules.area("y".repeat(101)));
    }

    @Test
    void cityAndPincodeRules() {
        assertEquals("Tiruchirappalli", ShopInputRules.city(" Tiruchirappalli "));
        assertEquals("St. Thomas Mount", ShopInputRules.city("St. Thomas   Mount"));
        for (String bad : new String[]{null, "", "A", "Chennai1", "<x>", "Ch@nnai"}) {
            assertThrows(IllegalArgumentException.class, () -> ShopInputRules.city(bad), String.valueOf(bad));
        }
        assertEquals("600001", ShopInputRules.pincode(" 600001 "));
        for (String bad : new String[]{null, "", "60001", "6000011", "abcdef", "012345", "6 0 0 0 0 1", "+60001"}) {
            assertThrows(IllegalArgumentException.class, () -> ShopInputRules.pincode(bad), String.valueOf(bad));
        }
    }

    @Test
    void upiIdIsOptionalButMustLookRight() {
        assertNull(ShopInputRules.upiId(null));
        assertNull(ShopInputRules.upiId("  "));
        assertEquals("shop.name-1@oksbi", ShopInputRules.upiId(" shop.name-1@oksbi "));
        for (String bad : new String[]{"nobank", "@oksbi", "a@", "a b@bank", "a@@bank", "x@1bank", "a@bank.com", "a".repeat(70) + "@bank"}) {
            assertThrows(IllegalArgumentException.class, () -> ShopInputRules.upiId(bad), bad);
        }
    }

    @Test
    void gpsRules() {
        assertEquals("13.0827,80.2707", ShopInputRules.gps(" 13.0827 , 80.2707 "));
        assertEquals("-33.86,151.2", ShopInputRules.gps("-33.86,151.2"));
        for (String bad : new String[]{null, "", "abc", "13.08", "13,80,5", "91,10", "10,181", "NaN,10", "10,Infinity", "a,b"}) {
            assertThrows(IllegalArgumentException.class, () -> ShopInputRules.gps(bad), String.valueOf(bad));
        }
    }

    // ----- step 2: address -----

    @Test
    void aWrongAddressValueSavesNothing() {
        shop.setShopName("Demo Shop");
        assertEquals("Please enter a valid 6-digit pincode",
                message(() -> service.saveAddress("owner@example.com", addr("12 Main Road", null, "Chennai", "6000", null))));
        assertEquals("City is required",
                message(() -> service.saveAddress("owner@example.com", addr("12 Main Road", null, " ", "600001", null))));
        assertEquals("Please enter a valid UPI ID (for example name@bank)",
                message(() -> service.saveAddress("owner@example.com", addr("12 Main Road", null, "Chennai", "600001", "nobank"))));
        assertNull(shop.getFullAddress());
        verify(shopRepository, never()).save(any(Shop.class));
    }

    @Test
    void theAddressIsSavedTrimmedWithAnOptionalAreaAndUpi() {
        shop.setShopName("Demo Shop");
        service.saveAddress("owner@example.com", addr("  12 Main Road ", " Anna Nagar ", " Chennai ", "600001", ""));
        assertEquals("12 Main Road", shop.getFullAddress());
        assertEquals("Anna Nagar", shop.getArea());
        assertEquals("Chennai", shop.getCity());
        assertEquals("600001", shop.getPincode());
        assertNull(shop.getUpiId());
    }

    // ----- skipping a step -----

    @Test
    void skippingTheFirstStepNeverLeavesAShopWithoutAnOwner() {
        when(shopRepository.findByOwner(owner)).thenReturn(Optional.empty());
        assertEquals("Please enter your shop details first",
                message(() -> service.saveAddress("owner@example.com", addr("12 Main Road", null, "Chennai", "600001", null))));
        var saved = org.mockito.ArgumentCaptor.forClass(Shop.class);
        verify(shopRepository, atLeastOnce()).save(saved.capture());
        assertSame(owner, saved.getValue().getOwner());
        assertEquals("owner@example.com", saved.getValue().getOwnerEmail());
        assertEquals(ShopStatus.DRAFT, saved.getValue().getStatus());
        assertNotNull(saved.getValue().getPublicCode());
    }

    @Test
    void locationAndUpiProofNeedTheEarlierSteps() {
        MockMultipartFile photo = new MockMultipartFile("shopPhoto", "shop.png", "image/png", png(100));
        assertEquals("Please complete the earlier steps first",
                message(() -> service.submitLocation("owner@example.com", photo, "13.08,80.27")));
        MockMultipartFile shot = new MockMultipartFile("screenshot", "pay.png", "image/png", png(100));
        assertEquals("Please complete the earlier steps first",
                message(() -> service.submitUpiProof("owner@example.com", shot)));
        assertEquals(ShopStatus.DRAFT, shop.getStatus());
        verifyNoInteractions(fileStorageService);
    }

    // ----- step 4: location -----

    @Test
    void theLocationStepChecksThePhotoAndThePosition() {
        complete(shop);
        assertEquals("Shop photo is required",
                message(() -> service.submitLocation("owner@example.com", null, "13.08,80.27")));
        MockMultipartFile text = new MockMultipartFile("shopPhoto", "a.png", "image/png", "not a picture".getBytes());
        assertTrue(message(() -> service.submitLocation("owner@example.com", text, "13.08,80.27")).toLowerCase().contains("shop photo"));
        MockMultipartFile big = new MockMultipartFile("shopPhoto", "a.png", "image/png", png(5 * 1024 * 1024 + 1));
        assertTrue(message(() -> service.submitLocation("owner@example.com", big, "13.08,80.27")).contains("5"));
        MockMultipartFile ok = new MockMultipartFile("shopPhoto", "a.png", "image/png", png(100));
        assertEquals("Location is not valid. Please capture it again",
                message(() -> service.submitLocation("owner@example.com", ok, "200,300")));
        assertEquals(ShopStatus.DRAFT, shop.getStatus());
        assertNull(shop.getShopPhotoPath());
        verify(fileStorageService, never()).store(any(), any(), any());
    }

    @Test
    void aGoodLocationMovesTheShopToReviewAndKeepsAnEarlierPhoto() {
        complete(shop);
        when(fileStorageService.store(any(), any(), any())).thenReturn("shop-photos/new.png");
        service.submitLocation("owner@example.com", new MockMultipartFile("shopPhoto", "a.png", "image/png", png(100)), " 13.08 , 80.27 ");
        assertEquals(ShopStatus.SUBMITTED_FOR_REVIEW, shop.getStatus());
        assertEquals("13.08,80.27", shop.getGpsLocation());
        assertEquals("shop-photos/new.png", shop.getShopPhotoPath());

        // going back and sending only a new position keeps the photo
        service.submitLocation("owner@example.com", null, "13.09,80.28");
        assertEquals("shop-photos/new.png", shop.getShopPhotoPath());
        assertEquals("13.09,80.28", shop.getGpsLocation());
    }

    @Test
    void aVerifiedOrSuspendedShopCannotBePushedBackToReview() {
        complete(shop);
        shop.setShopPhotoPath("shop-photos/x.png");
        shop.setGpsLocation("13.08,80.27");
        shop.setStatus(ShopStatus.APPROVE);
        assertEquals("Your shop is already verified",
                message(() -> service.submitLocation("owner@example.com", null, "13.0,80.0")));
        assertEquals("Your shop is already verified",
                message(() -> service.submitUpiProof("owner@example.com", new MockMultipartFile("screenshot", "p.png", "image/png", png(100)))));
        assertEquals(ShopStatus.APPROVE, shop.getStatus());
        assertEquals("13.08,80.27", shop.getGpsLocation());
        shop.setStatus(ShopStatus.SUSPENSE);
        assertEquals("Your shop is suspended. Please contact support",
                message(() -> service.submitLocation("owner@example.com", null, "13.0,80.0")));
    }

    // ----- step 5: UPI link -----

    @Test
    void theUpiLinkUsesTheConfiguredIdAndTheShopsOwnReference() {
        shop.setId(java.util.UUID.fromString("00000000-0000-0000-0000-000000000042"));
        String link = service.getUpiLink("owner@example.com");
        assertTrue(link.startsWith("upi://pay?pa=platform@bank&pn=qshopn&am=1&cu=INR"));
        assertTrue(link.endsWith("VERIFY_SHOP_00000000-0000-0000-0000-000000000042"));

        when(platformSettingRepository.findById(ShopOnboardingServiceImpl.KEY_ONBOARDING_UPI_ID))
                .thenReturn(Optional.of(new com.synix.uwait_backend.model.PlatformSetting(
                        ShopOnboardingServiceImpl.KEY_ONBOARDING_UPI_ID, "admin@oksbi", null, "admin@qshopn.com")));
        when(platformSettingRepository.findById(ShopOnboardingServiceImpl.KEY_ONBOARDING_UPI_NAME))
                .thenReturn(Optional.of(new com.synix.uwait_backend.model.PlatformSetting(
                        ShopOnboardingServiceImpl.KEY_ONBOARDING_UPI_NAME, "QShopn", null, "admin@qshopn.com")));
        String overridden = service.getUpiLink("owner@example.com");
        assertTrue(overridden.startsWith("upi://pay?pa=admin@oksbi&pn=QShopn&am=1&cu=INR"));
    }

    // ----- an owner who stopped in the middle continues at the first unfinished step -----

    @Test
    void theOwnerContinuesAtTheFirstStepThatIsNotSavedYet() {
        when(shopRepository.findByOwner_Email("owner@example.com")).thenReturn(Optional.empty());
        assertEquals("/onboarding/info", service.nextStep("owner@example.com"));

        when(shopRepository.findByOwner_Email("owner@example.com")).thenReturn(Optional.of(shop));
        assertEquals("/onboarding/info", service.nextStep("owner@example.com"));

        shop.setShopName("Demo Shop");
        shop.setCategory("Grocery");
        shop.setWhatsappNumber("9876543210");
        assertEquals("/onboarding/address", service.nextStep("owner@example.com"));

        shop.setFullAddress("12 Main Road");
        shop.setCity("Chennai");
        assertEquals("/onboarding/address", service.nextStep("owner@example.com")); // pincode still missing
        shop.setPincode("600001");
        assertEquals("/onboarding/branding", service.nextStep("owner@example.com"));

        shop.setLogoPath("logos/a.png");
        assertEquals("/onboarding/location", service.nextStep("owner@example.com"));
        shop.setGpsLocation("13.08,80.27");
        assertEquals("/onboarding/location", service.nextStep("owner@example.com")); // photo still missing
        shop.setShopPhotoPath("shop-photos/a.png");
        assertEquals("/onboarding/upi-verify", service.nextStep("owner@example.com"));

        shop.setUpiScreenshotPath("upi-screenshots/a.png");
        assertEquals("done", service.nextStep("owner@example.com"));

        // An already-approved shop with location proof cannot re-submit location/UPI steps.
        shop.setStatus(ShopStatus.APPROVE);
        assertEquals("done", service.nextStep("owner@example.com"));

        // If location/UPI proof was never uploaded yet, onboarding still resumes at location and allows submission.
        shop.setShopPhotoPath(null);
        shop.setGpsLocation(null);
        shop.setUpiScreenshotPath(null);
        assertEquals("/onboarding/location", service.nextStep("owner@example.com"));
        when(fileStorageService.store(any(), any(), any())).thenReturn("shop-photos/new.png");
        service.submitLocation("owner@example.com", new MockMultipartFile("shopPhoto", "a.png", "image/png", png(100)), "13.08,80.27");
        assertEquals(ShopStatus.SUBMITTED_FOR_REVIEW, shop.getStatus());
    }
}
