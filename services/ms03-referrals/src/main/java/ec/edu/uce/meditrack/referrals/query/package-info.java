/**
 * The query side (CQRS): who may see which referrals and how a referral is read. It answers from a
 * read model that a projector builds from the events of the referrals; it never touches the tables
 * of the commands. It knows no framework and no search engine.
 */
package ec.edu.uce.meditrack.referrals.query;
