/*
 * Copyright © 2008-2019, Province of British Columbia
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *         http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package ca.bc.gov.ols.geocoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import ca.bc.gov.ols.geocoder.api.data.SiteAddress;
import ca.bc.gov.ols.geocoder.data.ISite;
import ca.bc.gov.ols.geocoder.data.enumTypes.LocationDescriptor;

@Tag("Prod")
class GeocoderDataStorePidTest {
	private GeocoderDataStore datastore;
	private ISite firstSite;
	private ISite secondSite;

	@BeforeEach
	void setUp() {
		GeocoderFactory factory = new GeocoderFactory();
		factory.setUnitTestMode("TRUE");
		datastore = factory.getGeocoder().getDatastore();
		firstSite = datastore.getRawSiteByPid("028726014");
		secondSite = datastore.getRawSiteByPid("028726015");
	}

	@Test
	void returnsAllAddressesForPidAndSkipsSitesWithoutPrimaryAccessPoints() {
		setSitesByPid("007051981", Arrays.asList(null, firstSite, secondSite));

		List<SiteAddress> addresses = datastore.getSitesByPid("007051981",
				LocationDescriptor.ANY, 0);

		assertEquals(2, addresses.size());
		assertEquals("007051981", addresses.get(0).getPid());
		assertEquals(firstSite.getUuid().toString(), addresses.get(0).getSiteID());
		assertEquals("007051981", addresses.get(1).getPid());
		assertEquals(secondSite.getUuid().toString(), addresses.get(1).getSiteID());
	}

	@Test
	void singleAddressLookupUsesLastSiteAndUnknownPidReturnsNoResults() {
		setSitesByPid("007051981", Arrays.asList(firstSite, secondSite));
		setSitesByPid("111111111", List.of());

		assertSame(secondSite, datastore.getRawSiteByPid("007051981"));
		SiteAddress address = datastore.getSiteByPid("007051981", LocationDescriptor.ANY, 0);
		assertEquals(secondSite.getUuid().toString(), address.getSiteID());
		assertEquals("007051981", address.getPid());
		assertNull(datastore.getRawSiteByPid("111111111"));
		assertNull(datastore.getSiteByPid("999999999", LocationDescriptor.ANY, 0));
		assertEquals(0, datastore.getSitesByPid("111111111", LocationDescriptor.ANY, 0).size());
	}

	@SuppressWarnings("unchecked")
	private void setSitesByPid(String pid, List<ISite> sites) {
		try {
			Field field = GeocoderDataStore.class.getDeclaredField("sitesByPid");
			field.setAccessible(true);
			((Map<String, List<ISite>>)field.get(datastore)).put(pid, sites);
		} catch(ReflectiveOperationException e) {
			throw new AssertionError("Unable to set PID lookup test data", e);
		}
	}
}
